package com.xxbwarsxx.timelinewrapped.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Supports current Android semanticSegments exports and older Takeout timelineObjects.
 * Each JSON array entry is processed separately. Raw Wi-Fi scans and device identifiers
 * inside rawSignals are deliberately skipped; the app only needs the semantic location data.
 */
object TimelineParser {
    fun parse(file: File): TimelineDataset {
        require(file.exists() && file.isFile) { "A kiválasztott fájl nem található." }
        val records = ArrayList<TimelineRecord>()
        val routes = ArrayList<TimelineRoute>()
        val memories = ArrayList<JourneyMemory>()
        var profile = TimelineProfile()
        var parsed = 0
        var nextId = 0

        FileInputStream(file).use { input ->
            InputStreamReader(input, StandardCharsets.UTF_8).use { stream ->
                JsonReader(stream).use { reader ->
                    reader.isLenient = true
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "semanticSegments" -> {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val element = JsonParser.parseReader(reader)
                                    if (element.isJsonObject) {
                                        val segment = element.asJsonObject
                                        parseSemantic(segment, nextId++)?.let(records::add)
                                        parseRoute(segment)?.let(routes::add)
                                        parseJourneyMemory(segment)?.let(memories::add)
                                    }
                                    parsed++
                                }
                                reader.endArray()
                            }
                            "timelineObjects" -> {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val element = JsonParser.parseReader(reader)
                                    if (element.isJsonObject) {
                                        parseLegacy(element.asJsonObject, nextId++)?.let(records::add)
                                    }
                                    parsed++
                                }
                                reader.endArray()
                            }
                            "userLocationProfile" -> {
                                val element = JsonParser.parseReader(reader)
                                if (element.isJsonObject) profile = parseProfile(element.asJsonObject)
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
        }
        return TimelineDataset(
            records = records.sortedBy { it.start },
            parsedSegments = parsed,
            routePaths = routes,
            profile = profile,
            journeyMemories = memories
        )
    }

    private fun parseSemantic(obj: JsonObject, id: Int): TimelineRecord? {
        val start = parseInstant(obj.string("startTime")) ?: return null
        val end = parseInstant(obj.string("endTime"))
        val visit = obj.objectAt("visit")
        if (visit != null) {
            val candidate = visit.objectAt("topCandidate")
            val coordinates = parseCoordinates(candidate?.get("placeLocation") ?: visit.get("placeLocation"))
            val rawName = candidate?.string("name") ?: visit.string("name")
            val placeName = normaliseGooglePlaceName(rawName)
                ?: friendlyPlaceType(candidate?.string("semanticType") ?: visit.string("semanticType"))
            return TimelineRecord(
                id = id,
                start = start,
                end = end,
                kind = RecordKind.VISIT,
                placeId = candidate?.string("placeId") ?: visit.string("placeId"),
                placeName = placeName,
                latitude = coordinates?.first,
                longitude = coordinates?.second
            )
        }

        val activity = obj.objectAt("activity")
        if (activity != null) {
            val candidate = activity.objectAt("topCandidate")
            val mode = candidate?.string("type") ?: activity.string("type") ?: "OTHER"
            val startPoint = parseCoordinates(activity.get("start"))
            val endPoint = parseCoordinates(activity.get("end"))
            val distance = activity.double("distanceMeters")
                ?: activity.double("distance")
                ?: parsePathDistance(obj)
            return TimelineRecord(
                id = id,
                start = start,
                end = end,
                kind = RecordKind.MOVEMENT,
                distanceMeters = distance.coerceAtLeast(0.0),
                transportMode = mode,
                latitude = startPoint?.first ?: endPoint?.first,
                longitude = startPoint?.second ?: endPoint?.second
            )
        }

        // A standalone timelinePath is a GPS trace, not another trip-distance record.
        // Keeping it out of the movement totals prevents double-counting with activities.
        return null
    }

    private fun normaliseGooglePlaceName(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return friendlyPlaceType(value) ?: value.takeUnless {
            it.uppercase() in setOf("UNKNOWN", "UNSPECIFIED", "OTHER", "SEARCHED_ADDRESS")
        }
    }

    private fun friendlyPlaceType(raw: String?): String? = when (raw?.trim()?.uppercase()) {
        "INFERRED_HOME" -> "Otthon (becsült)"
        "INFERRED_WORK", "WORK" -> "Munkahely (becsült)"
        "SEARCHED_ADDRESS" -> "Keresett cím"
        "UNKNOWN", "UNSPECIFIED", "OTHER" -> null
        else -> null
    }

    private fun parseRoute(obj: JsonObject): TimelineRoute? {
        val path = obj.arrayAt("timelinePath") ?: return null
        val points = path.mapNotNull { item ->
            if (item.isJsonObject) {
                parseGeo(item.asJsonObject.string("point"))?.let { GeoPoint(it.first, it.second) }
            } else null
        }
        if (points.size < 2) return null
        return TimelineRoute(
            points = points,
            start = parseInstant(obj.string("startTime")),
            end = parseInstant(obj.string("endTime"))
        )
    }

    private fun parseJourneyMemory(obj: JsonObject): JourneyMemory? {
        val trip = obj.objectAt("timelineMemory")?.objectAt("trip") ?: return null
        val distance = trip.double("distanceFromOriginKms") ?: return null
        val destinations = trip.arrayAt("destinations")?.size() ?: 0
        return JourneyMemory(
            start = parseInstant(obj.string("startTime")),
            distanceFromOriginKm = distance.coerceAtLeast(0.0),
            destinationCount = destinations
        )
    }

    private fun parseProfile(obj: JsonObject): TimelineProfile {
        val frequentPlaces = obj.arrayAt("frequentPlaces")?.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val place = element.asJsonObject
            val coordinates = parseGeo(place.string("placeLocation"))
            ProfilePlace(
                placeId = place.string("placeId"),
                label = place.string("label"),
                latitude = coordinates?.first,
                longitude = coordinates?.second
            )
        }.orEmpty()

        val frequentTrips = obj.arrayAt("frequentTrips")?.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val trip = element.asJsonObject
            val distribution = trip.arrayAt("modeDistribution")?.mapNotNull { share ->
                if (!share.isJsonObject) null else ModeShare(
                    share.asJsonObject.string("mode") ?: "UNKNOWN",
                    share.asJsonObject.double("rate") ?: 0.0
                )
            }.orEmpty()
            FrequentTrip(
                waypointIds = trip.arrayAt("waypointIds")?.mapNotNull {
                    runCatching { it.asString }.getOrNull()
                }.orEmpty(),
                modeDistribution = distribution,
                startTimeMinutes = trip.int("startTimeMinutes") ?: 0,
                endTimeMinutes = trip.int("endTimeMinutes") ?: 0,
                durationMinutes = trip.int("durationMinutes") ?: 0,
                confidence = trip.double("confidence") ?: 0.0,
                commuteDirection = trip.string("commuteDirection") ?: "UNKNOWN"
            )
        }.orEmpty()

        val affinities = obj.objectAt("persona")?.arrayAt("travelModeAffinities")?.mapNotNull { element ->
            if (!element.isJsonObject) null else ModeAffinity(
                element.asJsonObject.string("mode") ?: "UNKNOWN",
                element.asJsonObject.double("affinity") ?: 0.0
            )
        }.orEmpty()

        return TimelineProfile(frequentPlaces, frequentTrips, affinities)
    }

    private fun parseLegacy(obj: JsonObject, id: Int): TimelineRecord? {
        val visit = obj.objectAt("placeVisit")
        if (visit != null) {
            val duration = visit.objectAt("duration")
            val start = parseInstant(duration?.string("startTimestamp")) ?: return null
            val location = visit.objectAt("location")
            val coordinates = parseCoordinates(location)
            return TimelineRecord(
                id, start, parseInstant(duration?.string("endTimestamp")), RecordKind.VISIT,
                placeId = location?.string("placeId"),
                placeName = location?.string("name") ?: location?.string("address"),
                latitude = coordinates?.first,
                longitude = coordinates?.second
            )
        }

        val activity = obj.objectAt("activitySegment") ?: return null
        val duration = activity.objectAt("duration")
        val start = parseInstant(duration?.string("startTimestamp")) ?: return null
        val startPoint = parseCoordinates(activity.get("startLocation"))
        val endPoint = parseCoordinates(activity.get("endLocation"))
        return TimelineRecord(
            id = id,
            start = start,
            end = parseInstant(duration?.string("endTimestamp")),
            kind = RecordKind.MOVEMENT,
            distanceMeters = (activity.double("distance") ?: activity.double("distanceMeters") ?: 0.0).coerceAtLeast(0.0),
            transportMode = activity.string("activityType") ?: "OTHER",
            latitude = startPoint?.first ?: endPoint?.first,
            longitude = startPoint?.second ?: endPoint?.second
        )
    }

    private fun parsePathDistance(obj: JsonObject): Double {
        val path = obj.arrayAt("timelinePath") ?: return 0.0
        val points = path.mapNotNull { item ->
            if (item.isJsonObject) parseGeo(item.asJsonObject.string("point")) else null
        }
        return if (points.size < 2) 0.0 else points.zipWithNext().sumOf { (a, b) ->
            haversineMeters(a.first, a.second, b.first, b.second)
        }
    }

    private fun parseCoordinates(location: JsonElement?): Pair<Double, Double>? {
        if (location == null || location.isJsonNull) return null
        if (location.isJsonPrimitive) return parseGeo(runCatching { location.asString }.getOrNull())
        if (!location.isJsonObject) return null
        val obj = location.asJsonObject
        parseGeo(obj.string("latLng") ?: obj.string("latlng") ?: obj.string("point"))?.let { return it }
        val latE7 = obj.double("latitudeE7")
        val lonE7 = obj.double("longitudeE7")
        if (latE7 != null && lonE7 != null) return (latE7 / 10_000_000.0) to (lonE7 / 10_000_000.0)
        val lat = obj.double("latitude") ?: obj.double("lat")
        val lon = obj.double("longitude") ?: obj.double("lng") ?: obj.double("lon")
        return if (lat != null && lon != null) lat to lon else null
    }

    /** Google exports decorate coordinates with a degree sign, e.g. "47.53°, 21.63°". */
    private fun parseGeo(raw: String?): Pair<Double, Double>? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.removePrefix("geo:").trim().replace("°", "").replace("º", "")
        val parts = cleaned.split(",")
        if (parts.size < 2) return null
        val lat = parts[0].trim().toDoubleOrNull() ?: return null
        val lon = parts[1].trim().toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    private fun parseInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        runCatching { Instant.parse(raw) }.getOrNull()?.let { return it }
        runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()?.let { return it }
        runCatching { LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC) }.getOrNull()?.let { return it }
        val numeric = raw.toLongOrNull() ?: return null
        return runCatching {
            if (numeric > 100_000_000_000L) Instant.ofEpochMilli(numeric) else Instant.ofEpochSecond(numeric)
        }.getOrNull()
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val radius = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).let { it * it } + cos(Math.toRadians(lat1)) *
            cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
        return radius * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    }

    private fun JsonObject.objectAt(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.arrayAt(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.string(key: String): String? {
        val value = get(key) ?: return null
        if (value.isJsonNull || !value.isJsonPrimitive) return null
        return runCatching { value.asString }.getOrNull()
    }

    private fun JsonObject.double(key: String): Double? {
        val value = get(key) ?: return null
        if (value.isJsonNull || !value.isJsonPrimitive) return null
        return runCatching { value.asDouble }.getOrNull()
    }

    private fun JsonObject.int(key: String): Int? = double(key)?.toInt()
}
