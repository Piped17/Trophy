package dev.trophy.app.data

import androidx.room.withTransaction
import dev.trophy.app.data.db.TemplateEntity
import dev.trophy.app.data.db.TemplateExerciseEntity
import dev.trophy.app.data.db.TemplateItem
import dev.trophy.app.data.db.TrophyDatabase
import kotlinx.coroutines.flow.Flow

/** Workout templates (the schedule) and the exercises in them. */
class ScheduleRepository(
    private val db: TrophyDatabase,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    private val dao = db.templateDao()

    fun observeTemplates(): Flow<List<TemplateEntity>> = dao.observeAll()

    fun observeTemplate(id: String): Flow<TemplateEntity?> = dao.observe(id)

    fun observeItems(templateId: String): Flow<List<TemplateItem>> = dao.observeItems(templateId)

    suspend fun createTemplate(name: String): String {
        val id = ids.newId()
        dao.upsert(TemplateEntity(id = id, name = cleanName(name), updatedAt = clock.now()))
        return id
    }

    suspend fun rename(id: String, name: String) {
        val template = dao.get(id) ?: return
        dao.upsert(template.copy(name = cleanName(name), updatedAt = clock.now()))
    }

    suspend fun setScheduledDays(id: String, days: Int) {
        val template = dao.get(id) ?: return
        dao.upsert(template.copy(scheduledDays = days and Weekdays.ALL, updatedAt = clock.now()))
    }

    suspend fun delete(id: String) = db.withTransaction {
        val template = dao.get(id) ?: return@withTransaction
        val now = clock.now()
        dao.upsert(template.copy(deleted = true, updatedAt = now))
        dao.upsertItems(dao.getItems(id).map { it.copy(deleted = true, updatedAt = now) })
    }

    suspend fun addExercise(templateId: String, exerciseId: String, targetSets: Int = 3, targetReps: Int = 10) =
        db.withTransaction {
            val nextPosition = (dao.getItems(templateId).maxOfOrNull { it.position } ?: -1) + 1
            dao.upsertItems(
                listOf(
                    TemplateExerciseEntity(
                        id = ids.newId(),
                        templateId = templateId,
                        exerciseId = exerciseId,
                        position = nextPosition,
                        targetSets = targetSets.coerceIn(1, MAX_TARGET),
                        targetReps = targetReps.coerceIn(1, MAX_TARGET),
                        updatedAt = clock.now(),
                    ),
                ),
            )
        }

    suspend fun updateTargets(itemId: String, targetSets: Int, targetReps: Int) {
        val item = dao.getItem(itemId) ?: return
        dao.upsertItems(
            listOf(
                item.copy(
                    targetSets = targetSets.coerceIn(1, MAX_TARGET),
                    targetReps = targetReps.coerceIn(1, MAX_TARGET),
                    updatedAt = clock.now(),
                ),
            ),
        )
    }

    suspend fun removeItem(itemId: String) {
        val item = dao.getItem(itemId) ?: return
        dao.upsertItems(listOf(item.copy(deleted = true, updatedAt = clock.now())))
    }

    /** Moves an item one place up ([delta] = -1) or down ([delta] = 1). */
    suspend fun move(templateId: String, itemId: String, delta: Int) = db.withTransaction {
        val items = dao.getItems(templateId)
        val from = items.indexOfFirst { it.id == itemId }
        val to = from + delta
        if (from < 0 || to !in items.indices) return@withTransaction
        val reordered = items.toMutableList().apply { add(to, removeAt(from)) }
        val now = clock.now()
        dao.upsertItems(
            reordered.mapIndexedNotNull { index, item ->
                if (item.position == index) null else item.copy(position = index, updatedAt = now)
            },
        )
    }

    private fun cleanName(name: String): String = name.trim().ifEmpty { "Workout" }

    private companion object {
        const val MAX_TARGET = 100
    }
}
