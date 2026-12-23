package dev.trophy.app.data

import dev.trophy.app.data.db.ExerciseEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Fixed choices offered when creating a custom exercise; also the library's groups. */
object ExerciseCatalog {
    val muscleGroups = listOf("Chest", "Back", "Shoulders", "Legs", "Glutes", "Arms", "Core", "Full body")
    val equipment = listOf("Barbell", "Dumbbell", "Machine", "Cable", "Bodyweight", "Kettlebell", "Other")
}

@Serializable
private data class LibraryEntry(val id: String, val name: String, val muscleGroup: String, val equipment: String)

/**
 * Parses the bundled exercise library. Library ids are stable ("lib-..."), so seeding is
 * idempotent and the same exercise has the same id on every device and on the server.
 */
object ExerciseLibrary {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String, now: Long): List<ExerciseEntity> =
        json.decodeFromString<List<LibraryEntry>>(text).map {
            require(it.id.startsWith("lib-")) { "Library exercise id must start with lib-: ${it.id}" }
            ExerciseEntity(
                id = it.id,
                name = it.name,
                muscleGroup = it.muscleGroup,
                equipment = it.equipment,
                isCustom = false,
                updatedAt = now,
            )
        }
}
