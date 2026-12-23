package dev.trophy.server

import dev.trophy.shared.AuthResponse
import dev.trophy.shared.ExerciseDto
import dev.trophy.shared.RegisterRequest
import dev.trophy.shared.SessionDto
import dev.trophy.shared.SetDto
import dev.trophy.shared.SyncBatch
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.util.UUID

fun testConfig(authRequestsPerMinute: Int = 1000) = AppConfig(
    database = DatabaseConfig(
        url = "jdbc:h2:mem:test-${UUID.randomUUID()};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        user = "sa",
        password = "",
    ),
    jwtSecret = "test-secret-that-is-long-enough-to-be-valid",
    port = 0,
    authRequestsPerMinute = authRequestsPerMinute,
)

fun trophyTest(config: AppConfig = testConfig(), block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) =
    testApplication {
        application { module(config) }
        val client = createClient { install(ContentNegotiation) { json() } }
        block(client)
    }

suspend fun HttpClient.postJson(path: String, body: Any, token: String? = null): HttpResponse = post(path) {
    contentType(ContentType.Application.Json)
    token?.let { bearerAuth(it) }
    setBody(body)
}

suspend fun HttpClient.registerUser(email: String = "ada@example.com", password: String = "correct horse"): String =
    postJson("/api/auth/register", RegisterRequest(email, password, "Ada")).body<AuthResponse>().token

const val DAY = 86_400_000L

/** A finished workout of bench press with the given (weight, reps) sets. */
fun benchSession(sessionId: String, startedAt: Long, vararg sets: Pair<Double, Int>, deleted: Boolean = false) = SyncBatch(
    nickname = "Ada",
    exercises = listOf(ExerciseDto("lib-bench", "Bench Press", "Chest", "Barbell", false, false, 1, false)),
    sessions = listOf(SessionDto(sessionId, null, "Push", startedAt, startedAt + 3_600_000, "", startedAt, deleted)),
    sets = sets.mapIndexed { i, (w, r) -> SetDto("$sessionId-set-$i", sessionId, "lib-bench", 0, i, w, r, startedAt, false) },
)
