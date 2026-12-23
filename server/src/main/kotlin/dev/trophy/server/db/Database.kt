package dev.trophy.server.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import dev.trophy.server.DatabaseConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.transactions.transaction

object Users : Table("users") {
    val id = long("id").autoIncrement()
    val email = varchar("email", 254)
    val passwordHash = varchar("password_hash", 100)
    val nickname = varchar("nickname", 60)
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** Columns every synced table shares. */
abstract class SyncedTable(name: String) : Table(name) {
    val userId = long("user_id")
    val id = varchar("id", 64)
    val updatedAt = long("updated_at")
    val deleted = bool("deleted")
    override val primaryKey = PrimaryKey(userId, id)
}

object Exercises : SyncedTable("exercises") {
    val name = varchar("name", 120)
    val muscleGroup = varchar("muscle_group", 40)
    val equipment = varchar("equipment", 40)
    val isCustom = bool("is_custom")
    val archived = bool("archived")
}

object Templates : SyncedTable("templates") {
    val name = varchar("name", 120)
    val scheduledDays = integer("scheduled_days")
}

object TemplateExercises : SyncedTable("template_exercises") {
    val templateId = varchar("template_id", 64)
    val exerciseId = varchar("exercise_id", 64)
    val position = integer("position")
    val targetSets = integer("target_sets")
    val targetReps = integer("target_reps")
}

object Sessions : SyncedTable("sessions") {
    val templateId = varchar("template_id", 64).nullable()
    val name = varchar("name", 120)
    val startedAt = long("started_at")
    val finishedAt = long("finished_at").nullable()
    val notes = varchar("notes", 2000)
}

object WorkoutSets : SyncedTable("workout_sets") {
    val sessionId = varchar("session_id", 64)
    val exerciseId = varchar("exercise_id", 64)
    val exerciseOrder = integer("exercise_order")
    val setIndex = integer("set_index")
    val weightKg = double("weight_kg")
    val reps = integer("reps")
}

/** Owns the connection pool; migrates the schema with Flyway on start. */
class TrophyDatabase(config: DatabaseConfig) : AutoCloseable {
    private val dataSource = HikariDataSource(
        HikariConfig().apply {
            jdbcUrl = config.url
            username = config.user
            password = config.password
            maximumPoolSize = 5
        },
    )
    private val database: Database

    init {
        Flyway.configure().dataSource(dataSource).load().migrate()
        database = Database.connect(dataSource)
    }

    suspend fun <T> query(block: () -> T): T = withContext(Dispatchers.IO) { transaction(database) { block() } }

    override fun close() = dataSource.close()
}
