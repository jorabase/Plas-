package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "plus_aliases",
    indices = [Index(value = ["emailAddress"], unique = true)]
)
data class PlusAliasEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val emailAddress: String,
    val tag: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
)
