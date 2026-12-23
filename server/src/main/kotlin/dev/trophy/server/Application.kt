package dev.trophy.server

import dev.trophy.server.db.TrophyDatabase
import dev.trophy.shared.ErrorResponse
import dev.trophy.shared.LoginRequest
import dev.trophy.shared.RegisterRequest
import dev.trophy.shared.SyncBatch
import dev.trophy.shared.SyncResult
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.staticResources
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.time.DateTimeException
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes

data class UserPrincipal(val userId: Long)

private val log = LoggerFactory.getLogger("dev.trophy.server")
private val AUTH_LIMIT = RateLimitName("auth")

fun main() {
    val config = AppConfig.load(System.getenv(), dev = System.getProperty("trophy.dev") == "true")
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(config) }.start(wait = true)
}

fun Application.module(config: AppConfig) {
    val database = TrophyDatabase(config.database)
    monitor.subscribe(ApplicationStopped) { database.close() }
    val tokens = JwtTokens(config.jwtSecret)
    val auth = AuthService(database, tokens)
    val sync = SyncService(database)
    val stats = StatsService(database)

    install(CallLogging)
    install(SecurityHeaders)
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false }) }
    install(RequestBodyLimit) { bodyLimit { config.maxSyncBodyBytes } }
    install(RateLimit) {
        register(AUTH_LIMIT) {
            rateLimiter(limit = config.authRequestsPerMinute, refillPeriod = 1.minutes)
            requestKey { call -> call.request.origin.remoteAddress }
        }
    }
    install(Authentication) {
        jwt {
            verifier(tokens.verifier)
            validate { credential -> credential.payload.subject?.toLongOrNull()?.let(::UserPrincipal) }
            challenge { _, _ -> call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Sign in required")) }
        }
    }
    install(StatusPages) {
        exception<ApiError> { call, e -> call.respond(e.status, ErrorResponse(e.message ?: "Error")) }
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Malformed request body"))
        }
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Malformed request"))
        }
        exception<io.ktor.server.plugins.PayloadTooLargeException> { call, _ ->
            call.respond(HttpStatusCode.PayloadTooLarge, ErrorResponse("Request is too large"))
        }
        exception<Throwable> { call, e ->
            log.error("Unhandled error on ${call.request.local.uri}", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Internal server error"))
        }
        status(HttpStatusCode.TooManyRequests) { call, status ->
            call.respond(status, ErrorResponse("Too many attempts, try again in a minute"))
        }
    }

    routing {
        route("/api") {
            rateLimit(AUTH_LIMIT) {
                post("/auth/register") { call.respond(HttpStatusCode.Created, auth.register(call.receive<RegisterRequest>())) }
                post("/auth/login") { call.respond(auth.login(call.receive<LoginRequest>())) }
            }
            authenticate {
                post("/sync") { call.respond(SyncResult(sync.apply(call.userId(), call.receive<SyncBatch>()))) }
                get("/me") { call.respond(stats.me(call.userId())) }
                statsRoutes(stats)
            }
        }
        staticResources("/", "static")
    }
}

private fun Route.statsRoutes(stats: StatsService) {
    get("/stats/summary") { call.respond(stats.summary(call.userId(), call.zone())) }
    get("/stats/exercises") { call.respond(stats.exercises(call.userId())) }
    get("/stats/exercises/{id}") {
        val id = call.parameters["id"] ?: throw ApiError(HttpStatusCode.BadRequest, "Missing exercise id")
        val progress = stats.exerciseProgress(call.userId(), id) ?: throw ApiError(HttpStatusCode.NotFound, "No such exercise")
        call.respond(progress)
    }
    get("/sessions") {
        val limit = call.request.queryParameters["limit"]?.toIntOrNull()?.coerceIn(1, 100) ?: 20
        val before = call.request.queryParameters["before"]?.let {
            it.toLongOrNull() ?: throw ApiError(HttpStatusCode.BadRequest, "before must be a timestamp")
        }
        call.respond(stats.sessions(call.userId(), limit, before))
    }
}

private fun ApplicationCall.userId(): Long =
    principal<UserPrincipal>()?.userId ?: throw ApiError(HttpStatusCode.Unauthorized, "Sign in required")

/** The viewer's time zone (`?tz=Europe/Copenhagen`), used to bucket sessions into weeks. */
private fun ApplicationCall.zone(): ZoneId {
    val tz = request.queryParameters["tz"] ?: return ZoneId.of("UTC")
    return try {
        ZoneId.of(tz)
    } catch (e: DateTimeException) {
        throw ApiError(HttpStatusCode.BadRequest, "Unknown time zone")
    }
}

/** Conservative headers for the dashboard: no framing, no sniffing, scripts only from this origin. */
private val SecurityHeaders = createApplicationPlugin("SecurityHeaders") {
    onCall { call ->
        call.response.headers.append("X-Content-Type-Options", "nosniff")
        call.response.headers.append("Referrer-Policy", "no-referrer")
        call.response.headers.append("X-Frame-Options", "DENY")
        call.response.headers.append(
            "Content-Security-Policy",
            "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; frame-ancestors 'none'",
        )
    }
}
