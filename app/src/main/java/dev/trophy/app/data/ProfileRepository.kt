package dev.trophy.app.data

import dev.trophy.app.data.db.ProfileDao
import dev.trophy.app.data.db.ProfileEntity
import kotlinx.coroutines.flow.Flow

class ProfileRepository(private val dao: ProfileDao, private val clock: Clock) {
    fun observe(): Flow<ProfileEntity?> = dao.observe()

    suspend fun get(): ProfileEntity? = dao.get()

    suspend fun setNickname(nickname: String) {
        val clean = nickname.trim()
        require(clean.isNotEmpty()) { "Nickname must not be blank" }
        val current = dao.get()
        dao.upsert(
            current?.copy(nickname = clean, updatedAt = clock.now())
                ?: ProfileEntity(nickname = clean, updatedAt = clock.now()),
        )
    }

    suspend fun setEmail(email: String?) {
        val current = dao.get() ?: return
        dao.upsert(current.copy(email = email, updatedAt = clock.now()))
    }
}
