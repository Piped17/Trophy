package dev.trophy.app.sync

import dev.trophy.app.data.Clock
import dev.trophy.app.data.ProfileRepository
import dev.trophy.app.data.db.ExerciseEntity
import dev.trophy.app.data.db.SessionEntity
import dev.trophy.app.data.db.SetEntity
import dev.trophy.app.data.db.TemplateEntity
import dev.trophy.app.data.db.TemplateExerciseEntity
import dev.trophy.app.data.db.TrophyDatabase
import dev.trophy.shared.ExerciseDto
import dev.trophy.shared.LoginRequest
import dev.trophy.shared.RegisterRequest
import dev.trophy.shared.SessionDto
import dev.trophy.shared.SetDto
import dev.trophy.shared.SyncBatch
import dev.trophy.shared.TemplateDto
import dev.trophy.shared.TemplateExerciseDto
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.serialization.SerializationException
import java.io.IOException
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SyncOutcome {
    data class Synced(val rows: Int) : SyncOutcome
    data object NotSignedIn : SyncOutcome
    /** The server rejected the token; the user has been signed out. */
    data object SessionExpired : SyncOutcome
    data class Failed(val message: String) : SyncOutcome
}

sealed interface AuthOutcome {
    data object SignedIn : AuthOutcome
    data class Failed(val message: String) : AuthOutcome
}

/**
 * Push-only sync: the phone is the source of truth. Each run sends every row changed since
 * the last successful push (tracked by change number, see SyncTracking). The server upserts by
 * id and ignores rows older than what it has, so resending a batch is harmless.
 */
class SyncRepository(
    private val db: TrophyDatabase,
    private val profile: ProfileRepository,
    private val settings: SyncSettingsStore,
    private val api: TrophyApi,
    private val clock: Clock,
) {
    /** One sync, sign-in or server change at a time, so progress is never overwritten by a stale run. */
    private val lock = Mutex()

    suspend fun register(email: String, password: String): AuthOutcome = authenticate(email) {
        val nickname = profile.get()?.nickname ?: "Lifter"
        api.register(settings.current().serverUrl, RegisterRequest(email, password, nickname))
    }

    suspend fun login(email: String, password: String): AuthOutcome = authenticate(email) {
        api.login(settings.current().serverUrl, LoginRequest(email, password))
    }

    suspend fun signOut() = lock.withLock { signOutLocked() }

    suspend fun changeServer(url: String) = lock.withLock {
        settings.setServerUrl(url)
        profile.setEmail(null)
    }

    suspend fun sync(): SyncOutcome = lock.withLock {
        val current = settings.current()
        val token = current.token ?: return@withLock SyncOutcome.NotSignedIn
        val (pushedUpTo, batch) = collectPending(current.lastPushedSeq)
        try {
            // Chunks keep each request small; the server upserts by id, so a retry after a
            // partial failure just resends rows it already has.
            batch.chunked(MAX_ROWS_PER_REQUEST).forEach { api.push(current.serverUrl, token, it) }
            settings.markSynced(pushedUpTo, clock.now())
            SyncOutcome.Synced(batch.rowCount)
        } catch (e: ApiException) {
            if (e.status == HTTP_UNAUTHORIZED) {
                signOutLocked()
                SyncOutcome.SessionExpired
            } else {
                SyncOutcome.Failed(e.message ?: "Sync failed")
            }
        } catch (e: HttpRequestTimeoutException) {
            SyncOutcome.Failed("The server took too long to answer")
        } catch (e: IOException) {
            SyncOutcome.Failed("Can't reach the server: ${e.message ?: e.javaClass.simpleName}")
        } catch (e: SerializationException) {
            SyncOutcome.Failed("Unexpected answer from the server")
        }
    }

    /**
     * Reads the change counter and every row changed after [since] in one transaction, so the
     * batch is a consistent snapshot. Returns the counter value to store once the push succeeds.
     */
    suspend fun collectPending(since: Long): Pair<Long, SyncBatch> = db.withTransaction {
        val until = db.syncCounterDao().current()
        until to SyncBatch(
            nickname = profile.get()?.nickname,
            exercises = db.exerciseDao().changed(since, until).map { it.toDto() },
            templates = db.templateDao().changed(since, until).map { it.toDto() },
            templateExercises = db.templateDao().changedItems(since, until).map { it.toDto() },
            sessions = db.sessionDao().changed(since, until).map { it.toDto() },
            sets = db.setDao().changed(since, until).map { it.toDto() },
        )
    }

    private suspend fun signOutLocked() {
        settings.signOut()
        profile.setEmail(null)
    }

    private suspend fun authenticate(email: String, call: suspend () -> dev.trophy.shared.AuthResponse): AuthOutcome =
        lock.withLock {
            try {
                val response = call()
                settings.signIn(response.token)
                profile.setEmail(email.trim().lowercase())
                AuthOutcome.SignedIn
            } catch (e: ApiException) {
                AuthOutcome.Failed(e.message ?: "Sign-in failed")
            } catch (e: HttpRequestTimeoutException) {
                AuthOutcome.Failed("The server took too long to answer")
            } catch (e: IOException) {
                AuthOutcome.Failed("Can't reach the server: ${e.message ?: e.javaClass.simpleName}")
            } catch (e: SerializationException) {
                AuthOutcome.Failed("Unexpected answer from the server")
            }
        }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val MAX_ROWS_PER_REQUEST = 5_000
    }
}

private fun ExerciseEntity.toDto() =
    ExerciseDto(id, name, muscleGroup, equipment, isCustom, archived, updatedAt, deleted)

private fun TemplateEntity.toDto() = TemplateDto(id, name, scheduledDays, updatedAt, deleted)

private fun TemplateExerciseEntity.toDto() =
    TemplateExerciseDto(id, templateId, exerciseId, position, targetSets, targetReps, updatedAt, deleted)

private fun SessionEntity.toDto() =
    SessionDto(id, templateId, name, startedAt, finishedAt, notes, updatedAt, deleted)

private fun SetEntity.toDto() =
    SetDto(id, sessionId, exerciseId, exerciseOrder, setIndex, weightKg, reps, updatedAt, deleted)
