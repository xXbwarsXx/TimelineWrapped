package com.xxbwarsxx.timelinewrapped.data

import java.time.Duration
import java.time.Instant
import java.util.Locale

enum class RecordKind { VISIT, MOVEMENT }

data class GeoPoint(val latitude: Double, val longitude: Double)
data class TimelineRoute(val points: List<GeoPoint>, val start: Instant?, val end: Instant?)

data class ProfilePlace(
    val placeId: String?,
    val label: String?,
    val latitude: Double?,
    val longitude: Double?
)

data class ModeShare(val mode: String, val rate: Double)

data class FrequentTrip(
    val waypointIds: List<String>,
    val modeDistribution: List<ModeShare>,
    val startTimeMinutes: Int,
    val endTimeMinutes: Int,
    val durationMinutes: Int,
    val confidence: Double,
    val commuteDirection: String
)

data class ModeAffinity(val mode: String, val affinity: Double)
data class TimelineProfile(
    val frequentPlaces: List<ProfilePlace> = emptyList(),
    val frequentTrips: List<FrequentTrip> = emptyList(),
    val travelModeAffinities: List<ModeAffinity> = emptyList()
)

data class JourneyMemory(
    val start: Instant?,
    val distanceFromOriginKm: Double,
    val destinationCount: Int
)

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

data class TimelineDataset(
    val records: List<TimelineRecord>,
    val parsedSegments: Int,
    val routePaths: List<TimelineRoute> = emptyList(),
    val profile: TimelineProfile = TimelineProfile(),
    val journeyMemories: List<JourneyMemory> = emptyList()
)
