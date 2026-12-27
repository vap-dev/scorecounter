package com.vap.scorecounter.data

import kotlinx.coroutines.flow.Flow

/** CRUD профилей игроков (SPEC 3.3). */
class ProfileRepository(private val profileDao: PlayerProfileDao) {

    fun observeProfiles(): Flow<List<PlayerProfileEntity>> = profileDao.observeAll()

    suspend fun getProfile(id: Long): PlayerProfileEntity? = profileDao.getById(id)

    suspend fun createProfile(name: String, colorHex: String, avatarResId: Int): Long =
        profileDao.insert(PlayerProfileEntity(name = name, colorHex = colorHex, avatarResId = avatarResId))

    suspend fun updateProfile(id: Long, name: String, colorHex: String, avatarResId: Int) =
        profileDao.update(id, name, colorHex, avatarResId, customAvatarUri = null)

    suspend fun deleteProfile(id: Long) = profileDao.deleteById(id)
}
