package com.vap.scorecounter.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "player_profiles")
data class PlayerProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    // Заглушка Scoped Storage (SPEC 1.2): всегда null в v1.
    val customAvatarUri: String? = null
)
