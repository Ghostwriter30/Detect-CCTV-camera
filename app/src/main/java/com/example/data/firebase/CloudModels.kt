package com.example.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudCameraRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val cameraKey: String = "",
    val displayName: String = "",
    val address: String = "",
    val vendor: String = "",
    val discoverySource: String = "LAN_HOST",
    val status: String = "ACTIVE_IN_RANGE",
    val distanceMeters: Double = 0.0,
    val rssiDbm: Long = -60L,
    val openPorts: String = "",
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudSecurityNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = "AI_BRIEF",
    val content: String = "",
    val modelUsed: String = "gemini-3.8-flash",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudGameScore(
    @DocumentId val id: String = "",
    val userId: String = "",
    val score: Long = 0L,
    val waveReached: Long = 1L,
    val threatsNeutralized: Long = 0L,
    val mode: String = "STANDARD",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
