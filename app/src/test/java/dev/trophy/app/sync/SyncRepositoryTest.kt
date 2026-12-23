package dev.trophy.app.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.trophy.app.FakeClock
import dev.trophy.app.SequentialIds
import dev.trophy.app.addExercise
import dev.trophy.app.data.ProfileRepository
import dev.trophy.app.data.WorkoutRepository
import dev.trophy.app.data.db.TrophyDatabase
import dev.trophy.app.inMemoryDatabase
import dev.trophy.shared.SyncBatch
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

private class FakeSettingsStore(token: String? = "token") : SyncSettingsStore {
    override val settings = MutableStateFlow(SyncSettings("http://server", token, SyncSettings.NOTHING_PUSHED, SyncSettings.NEVER_SYNCED))
    override suspend fun setServerUrl(url: String) = settings.update { it.copy(serverUrl = url) }
    override suspend fun signIn(token: String) = settings.update { it.copy(token = token, lastPushedSeq = SyncSettings.NOTHING_PUSHED) }
    override suspend fun signOut() = settings.update { it.copy(token = null) }
    override suspend fun markSynced(pushedSeq: Long, at: Long) = settings.update { it.copy(lastPushedSeq = pushedSeq, lastSyncedAt = at) }
}

@RunWith(AndroidJUnit4::class)
class SyncRepositoryTest {
    private lateinit var db: TrophyDatabase
    private val clock = FakeClock()
    private val settings = FakeSettingsStore()
    private val pushed = mutableListOf<SyncBatch>()
    private var respondWith = HttpStatusCode.OK
    private var failWith: Exception? = null
    private lateinit var profile: ProfileRepository
    private lateinit var workouts: WorkoutRepository

    private val engine = MockEngine { request ->
        failWith?.let { throw it }
        pushed += Json.decodeFromString<SyncBatch>(request.body.toByteArray().decodeToString())
        val body = if (respondWith.value == 200) """{"accepted":1}""" else """{"error":"nope"}"""
        respond(body, respondWith, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    private lateinit var sync: SyncRepository

    @Before
    fun setUp() = runTest {
        db = inMemoryDatabase()
        profile = ProfileRepository(db.profileDao(), clock)
        profile.setNickname("Ada")
        workouts = WorkoutRepository(db, clock, SequentialIds())
        val client = HttpClient(engine) {
            expectSuccess = false
            install(ContentNegotiation) { json() }
        }
        sync = SyncRepository(db, profile, settings, TrophyApi(client), clock)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `first sync sends everything, the next only what changed since`() = runTest {
        db.addExercise("bench")
        val sessionId = workouts.startWorkout(null)
        workouts.addExercise(sessionId, "bench")

        assertEquals(SyncOutcome.Synced(3), sync.sync())
        assertEquals("Ada", pushed[0].nickname)
        assertEquals(listOf("bench"), pushed[0].exercises.map { it.id })

        workouts.updateSet(db.setDao().getForSession(sessionId).single().id, 100.0, 5)
        assertEquals(SyncOutcome.Synced(1), sync.sync())
        assertEquals(100.0, pushed[1].sets.single().weightKg, 0.0)
        assertTrue(pushed[1].exercises.isEmpty())
    }

    @Test
    fun `soft deletes are pushed`() = runTest {
        db.addExercise("bench")
        val sessionId = workouts.startWorkout(null)
        sync.sync()

        workouts.discardWorkout(sessionId)
        sync.sync()

        assertTrue(pushed.last().sessions.single().deleted)
    }

    @Test
    fun `not signed in pushes nothing`() = runTest {
        settings.signOut()
        assertEquals(SyncOutcome.NotSignedIn, sync.sync())
        assertTrue(pushed.isEmpty())
    }

    @Test
    fun `rejected token signs the user out`() = runTest {
        respondWith = HttpStatusCode.Unauthorized
        assertEquals(SyncOutcome.SessionExpired, sync.sync())
        assertNull(settings.current().token)
    }

    @Test
    fun `a failed push is retried in full next time`() = runTest {
        db.addExercise("bench")
        failWith = IOException("offline")
        assertTrue(sync.sync() is SyncOutcome.Failed)
        assertEquals(SyncSettings.NOTHING_PUSHED, settings.current().lastPushedSeq)

        failWith = null
        sync.sync()
        assertEquals(listOf("bench"), pushed.single().exercises.map { it.id })
    }

    @Test
    fun `server errors are reported with the server's message`() = runTest {
        respondWith = HttpStatusCode.BadRequest
        assertEquals(SyncOutcome.Failed("nope"), sync.sync())
    }

    @Test
    fun `changes are found even if the wall clock goes backwards`() = runTest {
        db.addExercise("bench")
        val sessionId = workouts.startWorkout(null)
        workouts.addExercise(sessionId, "bench")
        sync.sync()

        clock.time -= 10 * 60 * 60 * 1000 // phone clock corrected back ten hours
        workouts.updateSet(db.setDao().getForSession(sessionId).single().id, 60.0, 10)
        sync.sync()

        assertEquals(60.0, pushed.last().sets.single().weightKg, 0.0)
    }

    @Test
    fun `a write from a stale entity copy is still tracked`() = runTest {
        db.addExercise("bench")
        val stale = db.exerciseDao().get("bench")!!
        sync.sync()

        db.exerciseDao().upsert(stale.copy(name = "Flat Bench"))
        sync.sync()

        assertEquals("Flat Bench", pushed.last().exercises.single().name)
    }

    @Test
    fun `rows written after collection are pushed next time`() = runTest {
        db.addExercise("bench")
        val (seenUpTo, first) = sync.collectPending(since = SyncSettings.NOTHING_PUSHED)
        db.addExercise("squat") // commits after the snapshot was taken
        val (_, second) = sync.collectPending(since = seenUpTo)

        assertEquals(listOf("bench"), first.exercises.map { it.id })
        assertEquals(listOf("squat"), second.exercises.map { it.id })
    }
}
