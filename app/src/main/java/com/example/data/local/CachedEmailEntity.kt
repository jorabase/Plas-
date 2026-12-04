package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_emails")
data class CachedEmailEntity(
    @PrimaryKey val uid: Long,
    val messageId: String,
    val fromAddress: String,
    val fromName: String,
    val toAddress: String,
    val deliveredTo: String,
    val subject: String,
    val dateHeader: String,
    val receivedTimestamp: Long,
    val snippet: String,
    val textBody: String,
    val detectedOtp: String?,
    val verificationUrl: String?,
    val isRead: Boolean = false
)
