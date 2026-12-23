package dev.trophy.server

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import dev.trophy.server.db.TrophyDatabase
import dev.trophy.server.db.Users
import dev.trophy.shared.AuthResponse
import dev.trophy.shared.LoginRequest
import dev.trophy.shared.RegisterRequest
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.exceptions.ExposedSQLException
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mindrot.jbcrypt.BCrypt
import java.time.Duration
import java.util.Date

/** An error that is safe to show to the client as-is. */
class ApiError(val status: HttpStatusCode, message: String) : Exception(message)

class JwtTokens(secret: String, private val ttl: Duration = Duration.ofDays(30)) {
    private val algorithm = Algorithm.HMAC256(secret)

    val verifier: JWTVerifier = JWT.require(algorithm).withIssuer(ISSUER).withAudience(AUDIENCE).build()

    fun issue(userId: Long, now: Long = System.currentTimeMillis()): String = JWT.create()
        .withIssuer(ISSUER)
        .withAudience(AUDIENCE)
        .withSubject(userId.toString())
        .withIssuedAt(Date(now))
        .withExpiresAt(Date(now + ttl.toMillis()))
        .sign(algorithm)

    companion object {
        const val ISSUER = "trophy"
        const val AUDIENCE = "trophy"
    }
}

class AuthService(private val db: TrophyDatabase, private val tokens: JwtTokens) {

    suspend fun register(request: RegisterRequest): AuthResponse {
        val email = normalizeEmail(request.email)
        val nickname = request.nickname.trim().take(MAX_NICKNAME).ifEmpty { "Lifter" }
        validatePassword(request.password)
        val hash = withContext(Dispatchers.Default) { BCrypt.hashpw(request.password, BCrypt.gensalt(BCRYPT_COST)) }
        val userId = try {
            db.query {
                if (Users.selectAll().where { Users.email eq email }.any()) throw emailTaken()
                Users.insert {
                    it[Users.email] = email
                    it[passwordHash] = hash
                    it[Users.nickname] = nickname
                    it[createdAt] = System.currentTimeMillis()
                } get Users.id
            }
        } catch (e: ExposedSQLException) {
            // Two registrations racing for the same email: the unique index wins.
            if (db.query { Users.selectAll().where { Users.email eq email }.any() }) throw emailTaken() else throw e
        }
        return AuthResponse(tokens.issue(userId), nickname)
    }

    suspend fun login(request: LoginRequest): AuthResponse {
        val email = normalizeEmail(request.email)
        val user = db.query { Users.selectAll().where { Users.email eq email }.singleOrNull() }
        // Check a dummy hash for unknown emails so response time doesn't reveal which emails exist.
        val hash = user?.get(Users.passwordHash) ?: DUMMY_HASH
        val matches = withContext(Dispatchers.Default) { BCrypt.checkpw(request.password, hash) }
        if (user == null || !matches) throw ApiError(HttpStatusCode.Unauthorized, "Wrong email or password")
        return AuthResponse(tokens.issue(user[Users.id]), user[Users.nickname])
    }

    private fun normalizeEmail(raw: String): String {
        val email = raw.trim().lowercase()
        if (email.length > MAX_EMAIL || !EMAIL.matches(email)) {
            throw ApiError(HttpStatusCode.BadRequest, "Enter a valid email address")
        }
        return email
    }

    private fun validatePassword(password: String) {
        if (password.length < MIN_PASSWORD) {
            throw ApiError(HttpStatusCode.BadRequest, "Password must be at least $MIN_PASSWORD characters")
        }
        // BCrypt only uses the first 72 bytes; refuse longer passwords rather than silently truncating.
        if (password.toByteArray().size > MAX_PASSWORD_BYTES) {
            throw ApiError(HttpStatusCode.BadRequest, "Password is too long")
        }
    }

    private fun emailTaken() = ApiError(HttpStatusCode.Conflict, "An account with this email already exists")

    private companion object {
        const val BCRYPT_COST = 12
        const val MIN_PASSWORD = 8
        const val MAX_PASSWORD_BYTES = 72
        const val MAX_EMAIL = 254
        const val MAX_NICKNAME = 60
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
        val DUMMY_HASH: String = BCrypt.hashpw("not-a-real-password", BCrypt.gensalt(BCRYPT_COST))
    }
}
