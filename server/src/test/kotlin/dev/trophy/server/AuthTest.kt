package dev.trophy.server

import dev.trophy.shared.AuthResponse
import dev.trophy.shared.ErrorResponse
import dev.trophy.shared.LoginRequest
import dev.trophy.shared.RegisterRequest
import dev.trophy.shared.SyncBatch
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AuthTest {
    @Test
    fun `register then login with the same credentials`() = trophyTest { client ->
        val register = client.postJson("/api/auth/register", RegisterRequest("Ada@Example.com ", "correct horse", "Ada"))
        assertEquals(HttpStatusCode.Created, register.status)

        val login = client.postJson("/api/auth/login", LoginRequest("ada@example.com", "correct horse"))
        assertEquals(HttpStatusCode.OK, login.status)
        assertEquals("Ada", login.body<AuthResponse>().nickname)
    }

    @Test
    fun `duplicate email is rejected`() = trophyTest { client ->
        client.registerUser()
        val again = client.postJson("/api/auth/register", RegisterRequest("ADA@example.com", "another password", "Ada 2"))
        assertEquals(HttpStatusCode.Conflict, again.status)
    }

    @Test
    fun `weak password and bad email are rejected`() = trophyTest { client ->
        assertEquals(
            HttpStatusCode.BadRequest,
            client.postJson("/api/auth/register", RegisterRequest("ada@example.com", "short", "Ada")).status,
        )
        assertEquals(
            HttpStatusCode.BadRequest,
            client.postJson("/api/auth/register", RegisterRequest("not-an-email", "long enough pw", "Ada")).status,
        )
    }

    @Test
    fun `wrong password and unknown email get the same answer`() = trophyTest { client ->
        client.registerUser()
        val wrong = client.postJson("/api/auth/login", LoginRequest("ada@example.com", "wrong password"))
        val unknown = client.postJson("/api/auth/login", LoginRequest("bob@example.com", "wrong password"))
        assertEquals(HttpStatusCode.Unauthorized, wrong.status)
        assertEquals(HttpStatusCode.Unauthorized, unknown.status)
        assertEquals(wrong.body<ErrorResponse>(), unknown.body<ErrorResponse>())
    }

    @Test
    fun `data endpoints require a valid token`() = trophyTest { client ->
        assertEquals(HttpStatusCode.Unauthorized, client.postJson("/api/sync", SyncBatch()).status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/stats/summary").status)
        val forged = client.get("/api/stats/summary") { bearerAuth("eyJhbGciOiJIUzI1NiJ9.e30.not-a-signature") }
        assertEquals(HttpStatusCode.Unauthorized, forged.status)
    }

    @Test
    fun `login attempts are rate limited`() = trophyTest(testConfig(authRequestsPerMinute = 3)) { client ->
        val statuses = (1..4).map { client.postJson("/api/auth/login", LoginRequest("ada@example.com", "whatever pw")).status }
        assertEquals(List(3) { HttpStatusCode.Unauthorized } + HttpStatusCode.TooManyRequests, statuses)
    }

    @Test
    fun `dashboard is served with security headers`() = trophyTest { client ->
        val page = client.get("/")
        assertEquals(HttpStatusCode.OK, page.status)
        assertTrue(page.headers["Content-Security-Policy"].orEmpty().contains("script-src 'self'"))
    }
}
