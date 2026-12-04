package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlusMailDao {

    @Query("SELECT * FROM plus_aliases ORDER BY isPinned DESC, createdAt DESC")
    fun observeAliases(): Flow<List<PlusAliasEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlias(alias: PlusAliasEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAliases(aliases: List<PlusAliasEntity>)

    @Query("UPDATE plus_aliases SET isPinned = :pinned WHERE id = :id")
    suspend fun updateAliasPinned(id: Long, pinned: Boolean)

    @Query("UPDATE plus_aliases SET note = :note WHERE id = :id")
    suspend fun updateAliasNote(id: Long, note: String)

    @Query("DELETE FROM plus_aliases WHERE id = :id")
    suspend fun deleteAliasById(id: Long)

    @Query("SELECT * FROM cached_emails ORDER BY receivedTimestamp DESC, ABS(uid) DESC")
    fun observeEmails(): Flow<List<CachedEmailEntity>>

    @Query("SELECT * FROM cached_emails WHERE uid = :uid LIMIT 1")
    fun observeEmailByUid(uid: Long): Flow<CachedEmailEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmails(emails: List<CachedEmailEntity>)

    @Query("UPDATE cached_emails SET isRead = 1 WHERE uid = :uid")
    suspend fun markEmailRead(uid: Long)

    @Query("UPDATE cached_emails SET isRead = 1 WHERE isRead = 0")
    suspend fun markAllRead()

    @Query("DELETE FROM cached_emails WHERE uid = :uid")
    suspend fun deleteEmailByUid(uid: Long)

    @Query("SELECT uid FROM cached_emails")
    suspend fun getCachedUids(): List<Long>

    @Query("DELETE FROM cached_emails")
    suspend fun clearCachedEmails()
}
