package dev.trophy.server

import dev.trophy.server.db.TrophyDatabase
import dev.trophy.shared.SetDto
import dev.trophy.shared.SyncResult
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncAndStatsTest {
    private val now = System.currentTimeMillis()

    @Test
    fun `synced workouts show up in stats`() = trophyTest { client ->
        val token = client.registerUser()
        val sync = client.postJson("/api/sync", benchSession("s1", now - 2 * DAY, 100.0 to 5, 100.0 to 5), token)
        assertEquals(HttpStatusCode.OK, sync.status)
        assertEquals(SyncResult(4), sync.body())
        client.postJson("/api/sync", benchSession("s2", now - DAY, 105.0 to 3, 95.0 to 8), token)

        val summary = client.get("/api/stats/summary?tz=Europe/Copenhagen") { bearerAuth(token) }.body<Summary>()
        assertEquals(2, summary.totalSessions)
        assertEquals(1000.0 + 315.0 + 760.0, summary.totalVolumeKg, 1e-9)
        assertEquals(12, summary.weeks.size)

        val exercises = client.get("/api/stats/exercises") { bearerAuth(token) }.body<List<ExerciseStat>>()
        val bench = exercises.single()
        assertEquals(2, bench.sessions)
        assertEquals(105.0, bench.records.heaviestKg)
        assertEquals(760.0, bench.records.bestSetVolumeKg)

        val progress = client.get("/api/stats/exercises/lib-bench") { bearerAuth(token) }.body<ExerciseProgress>()
        assertEquals(listOf(100.0, 105.0), progress.points.map { it.topWeightKg })

        val sessions = client.get("/api/sessions?limit=1") { bearerAuth(token) }.body<List<SessionView>>()
        assertEquals("s2", sessions.single().id)
        assertEquals(listOf(SetView(105.0, 3), SetView(95.0, 8)), sessions.single().exercises.single().sets)

        val older = client.get("/api/sessions?before=${sessions.single().startedAt}") { bearerAuth(token) }.body<List<SessionView>>()
        assertEquals(listOf("s1"), older.map { it.id })

        val me = client.get("/api/me") { bearerAuth(token) }.body<Me>()
        assertEquals(Me("Ada", "ada@example.com", 2), me)
    }

    @Test
    fun `replaying a batch changes nothing`() = trophyTest { client ->
        val token = client.registerUser()
        val batch = benchSession("s1", now - DAY, 100.0 to 5)
        client.postJson("/api/sync", batch, token)
        client.postJson("/api/sync", batch, token)

        val summary = client.get("/api/stats/summary") { bearerAuth(token) }.body<Summary>()
        assertEquals(1, summary.totalSessions)
        assertEquals(500.0, summary.totalVolumeKg)
    }

    @Test
    fun `an older copy of a row never overwrites a newer one`() = trophyTest { client ->
        val token = client.registerUser()
        val original = benchSession("s1", now - DAY, 100.0 to 5)
        val edited = original.copy(sets = original.sets.map { it.copy(reps = 8, updatedAt = it.updatedAt + 1_000) })
        client.postJson("/api/sync", edited, token)
        client.postJson("/api/sync", original, token) // a delayed retry of the earlier push

        val sets = client.get("/api/sessions") { bearerAuth(token) }.body<List<SessionView>>().single().exercises.single().sets
        assertEquals(listOf(SetView(100.0, 8)), sets)
    }

    @Test
    fun `later pushes update and soft-delete rows`() = trophyTest { client ->
        val token = client.registerUser()
        client.postJson("/api/sync", benchSession("s1", now - DAY, 100.0 to 5), token)
        client.postJson("/api/sync", benchSession("s2", now, 80.0 to 5), token)
        client.postJson("/api/sync", benchSession("s1", now - DAY, 100.0 to 5, deleted = true), token)

        val sessions = client.get("/api/sessions") { bearerAuth(token) }.body<List<SessionView>>()
        assertEquals(listOf("s2"), sessions.map { it.id })
    }

    @Test
    fun `users only ever see their own data, even with the same row ids`() = trophyTest { client ->
        val ada = client.registerUser("ada@example.com")
        val bob = client.registerUser("bob@example.com")
        client.postJson("/api/sync", benchSession("s1", now - DAY, 100.0 to 5), ada)
        client.postJson("/api/sync", benchSession("s1", now - DAY, 40.0 to 5), bob)

        val adaBench = client.get("/api/stats/exercises") { bearerAuth(ada) }.body<List<ExerciseStat>>().single()
        assertEquals(100.0, adaBench.records.heaviestKg)

        val carol = client.registerUser("carol@example.com")
        assertTrue(client.get("/api/sessions") { bearerAuth(carol) }.body<List<SessionView>>().isEmpty())
        assertEquals(HttpStatusCode.NotFound, client.get("/api/stats/exercises/lib-bench") { bearerAuth(carol) }.status)
    }

    @Test
    fun `invalid rows are rejected`() = trophyTest { client ->
        val token = client.registerUser()
        val batch = benchSession("s1", now, 100.0 to 5).let {
            it.copy(sets = listOf(SetDto("x", "s1", "lib-bench", 0, 0, 5000.0, 5, now, false)))
        }
        assertEquals(HttpStatusCode.BadRequest, client.postJson("/api/sync", batch, token).status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/stats/summary?tz=Mars/Base") { bearerAuth(token) }.status)
    }

    @Test
    fun `weekly buckets and streak follow the calendar`() = runBlocking {
        val db = TrophyDatabase(testConfig().database)
        db.use {
            val tokens = JwtTokens("x".repeat(32))
            val userId = tokens.verifier.verify(
                AuthService(db, tokens).register(dev.trophy.shared.RegisterRequest("ada@example.com", "long password", "Ada")).token,
            ).subject.toLong()
            // Wednesday 2026-12-23; sessions this week, last week, and three weeks ago.
            val today = LocalDate.of(2026, 12, 23)
            fun at(date: LocalDate) = date.atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
            val sync = SyncService(db)
            sync.apply(userId, benchSession("a", at(today.minusDays(1)), 100.0 to 5))
            sync.apply(userId, benchSession("b", at(today.minusDays(7)), 100.0 to 5))
            sync.apply(userId, benchSession("c", at(today.minusDays(21)), 100.0 to 5))

            val summary = StatsService(db).summary(userId, ZoneOffset.UTC, today, weekCount = 4)

            assertEquals(listOf("2026-11-30", "2026-12-07", "2026-12-14", "2026-12-21"), summary.weeks.map { it.weekStart })
            assertEquals(listOf(1, 0, 1, 1), summary.weeks.map { it.sessions })
            assertEquals(2, summary.streakWeeks)
            assertEquals(3, summary.sessionsThisMonth)
        }
    }
}
