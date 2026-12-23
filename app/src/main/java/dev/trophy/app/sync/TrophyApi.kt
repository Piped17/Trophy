package dev.trophy.app.sync

import dev.trophy.shared.AuthResponse
import dev.trophy.shared.ErrorResponse
import dev.trophy.shared.LoginRequest
import dev.trophy.shared.RegisterRequest
import dev.trophy.shared.SyncBatch
import dev.trophy.shared.SyncResult
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The server answered with an error status. [message] is the server's explanation. */
class ApiException(val status: Int, message: String) : Exception(message)

class TrophyApi(private val client: HttpClient) {

    suspend fun register(baseUrl: String, request: RegisterRequest): AuthResponse =
        post(baseUrl, "/api/auth/register", request, token = null).body()

    suspend fun login(baseUrl: String, request: LoginRequest): AuthResponse =
        post(baseUrl, "/api/auth/login", request, token = null).body()

    suspend fun push(baseUrl: String, token: String, batch: SyncBatch): SyncResult =
        post(baseUrl, "/api/sync", batch, token).body()

    private suspend inline fun <reified T> post(baseUrl: String, path: String, payload: T, token: String?): HttpResponse {
        val response = client.post(baseUrl.trimEnd('/') + path) {
            contentType(ContentType.Application.Json)
            token?.let { bearerAuth(it) }
            setBody(payload)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, errorMessage(response))
        }
        return response
    }

    private suspend fun errorMessage(response: HttpResponse): String {
        val text = response.bodyAsText()
        return try {
            json.decodeFromString<ErrorResponse>(text).error
        } catch (_: SerializationException) {
            "Server error ${response.status.value}"
        } catch (_: IllegalArgumentException) {
            "Server error ${response.status.value}"
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun createClient(): HttpClient = HttpClient(OkHttp) {
            expectSuccess = false
            install(ContentNegotiation) { json(json) }
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 60_000
            }
        }
    }
}
