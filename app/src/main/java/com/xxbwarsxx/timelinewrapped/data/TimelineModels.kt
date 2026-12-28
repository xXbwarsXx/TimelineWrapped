package com.xxbwarsxx.timelinewrapped.data

import java.time.Instant
import java.time.Duration
import java.util.Locale

enum class RecordKind { VISIT, MOVEMENT }

data class TimelineRecord(
    val id: Int,
    val start: Instant,
    val end: Instant?,
    val kind: RecordKind,
    val distanceMeters: Double = 0.0,
    val transportMode: String = "OTHER",
    val placeId: String? = null,
    val placeName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
) {
    val durationMinutes: Long
        get() {
            val finish = end ?: return 0L
            val minutes = Duration.between(start, finish).toMinutes()
            return if (minutes in 0..(48 * 60)) minutes else 0L
        }

    val placeKey: String
        get() = placeId ?: placeName?.takeIf { it.isNotBlank() }
            ?: if (latitude != null && longitude != null) {
                "%.4f,%.4f".format(Locale.US, latitude, longitude)
            } else "record-$id"
}

data class TimelineDataset(val records: List<TimelineRecord>, val parsedSegments: Int)
