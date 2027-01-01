package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversion_records")
data class ConversionRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaType: String, // "VIDEO", "PHOTO_UHDR", "MOTION_CLIP"
    val displayName: String,
    val outputUri: String,
    val targetFormat: String, // "HDR10", "HLG", "ULTRA_HDR", "HDR10_MOTION"
    val resolution: String,
    val fps: String,
    val bitrateMbps: Double,
    val maxCllNits: Int,
    val maxFallNits: Int,
    val colorTransfer: String,
    val colorStandard: String,
    val bitDepthLabel: String,
    val verifiedPassed: Boolean,
    val verificationSummary: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val savedToGallery: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
)
