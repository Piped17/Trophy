package dev.trophy.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/** Single-row counter behind [SyncTracking]. */
@Entity(tableName = "sync_counter")
data class SyncCounterEntity(@PrimaryKey val id: Int = 1, val value: Long = 0)

/**
 * Marks every write to a synced table with a fresh number from one counter (`changeSeq`).
 *
 * SQLite runs one write transaction at a time, so numbers are handed out in commit order and
 * never depend on the wall clock. Sync reads the counter and the rows in one snapshot, pushes
 * rows numbered above the last pushed value, and then stores the counter it read. A write that
 * commits later always gets a higher number, so nothing is ever skipped.
 */
object SyncTracking {
    /** Synced table → its columns except `changeSeq`. */
    private val tables = mapOf(
        "exercises" to listOf("id", "name", "muscleGroup", "equipment", "isCustom", "archived", "updatedAt", "deleted"),
        "templates" to listOf("id", "name", "scheduledDays", "updatedAt", "deleted"),
        "template_exercises" to listOf(
            "id", "templateId", "exerciseId", "position", "targetSets", "targetReps", "updatedAt", "deleted",
        ),
        "sessions" to listOf("id", "templateId", "name", "startedAt", "finishedAt", "notes", "updatedAt", "deleted"),
        "sets" to listOf(
            "id", "sessionId", "exerciseId", "exerciseOrder", "setIndex", "weightKg", "reps", "updatedAt", "deleted",
        ),
    )

    val callback = object : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) = install(db)
    }

    fun install(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO sync_counter (id, value) VALUES (1, 0)")
        tables.forEach { (table, columns) ->
            val stamp = """
                UPDATE sync_counter SET value = value + 1 WHERE id = 1;
                UPDATE $table SET changeSeq = (SELECT value FROM sync_counter WHERE id = 1) WHERE id = NEW.id;
            """.trimIndent()
            db.execSQL("CREATE TRIGGER IF NOT EXISTS ${table}_seq_insert AFTER INSERT ON $table BEGIN $stamp END")
            // Listing the columns (without changeSeq) keeps the trigger's own update from re-firing it.
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS ${table}_seq_update AFTER UPDATE OF ${columns.joinToString()} ON $table BEGIN $stamp END",
            )
        }
    }
}
