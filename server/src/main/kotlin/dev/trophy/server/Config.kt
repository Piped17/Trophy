package dev.trophy.server

data class DatabaseConfig(val url: String, val user: String, val password: String)

data class AppConfig(
    val database: DatabaseConfig,
    val jwtSecret: String,
    val port: Int,
    val authRequestsPerMinute: Int = 10,
    val maxSyncBodyBytes: Long = 10L * 1024 * 1024,
) {
    companion object {
        private const val MIN_SECRET_LENGTH = 32

        /**
         * Reads DATABASE_URL (JDBC), DATABASE_USER, DATABASE_PASSWORD, JWT_SECRET and PORT.
         * In dev mode a local H2 file database and a fixed secret are used instead.
         */
        fun load(env: Map<String, String>, dev: Boolean): AppConfig {
            val port = env["PORT"]?.toIntOrNull() ?: 8080
            if (dev) {
                return AppConfig(
                    database = DatabaseConfig(
                        url = "jdbc:h2:file:./build/dev-db/trophy;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
                        user = "sa",
                        password = "",
                    ),
                    jwtSecret = "dev-only-secret-do-not-use-in-production!",
                    port = port,
                )
            }
            val url = requireNotNull(env["DATABASE_URL"]) { "DATABASE_URL is not set (e.g. jdbc:postgresql://db:5432/trophy)" }
            val secret = requireNotNull(env["JWT_SECRET"]) { "JWT_SECRET is not set" }
            require(secret.length >= MIN_SECRET_LENGTH) { "JWT_SECRET must be at least $MIN_SECRET_LENGTH characters" }
            return AppConfig(
                database = DatabaseConfig(url, env["DATABASE_USER"].orEmpty(), env["DATABASE_PASSWORD"].orEmpty()),
                jwtSecret = secret,
                port = port,
            )
        }
    }
}
