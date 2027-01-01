package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quran_cards")
data class QuranCard(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val clipboardText: String,
    val imageUri: String? = null,
    val presetResName: String? = null, // "green", "blue", or null for default/custom
    val reciterIdentifier: String? = null,
    val notificationTriggerWord: String? = null,
    val youtubeUrl: String? = null,
    val sortOrder: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val scheduledHour: Int? = null,
    val scheduledPeriod: String? = null,
    val scheduledMinute: Int = 0,
    val scheduledDays: String? = null, // Comma-separated Calendar.DAY_OF_WEEK ints (1=Sun..7=Sat); null/empty = every day
    val durationMs: Long = 0L // Measured exact audio duration in milliseconds (0 if unknown/live)
)
