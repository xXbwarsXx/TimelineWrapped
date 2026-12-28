package com.xxbwarsxx.timelinewrapped.data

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
 * Supports the current Android semanticSegments export and older Takeout timelineObjects.
 * Each JSON array element is parsed independently to keep peak memory use predictable.
 */
object TimelineParser {
    fun parse(file: File): TimelineDataset {
        require(file.exists() && file.isFile) { "A kiválasztott fájl nem található." }
        val records = ArrayList<TimelineRecord>()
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
                                    if (element.isJsonObject) parseSemantic(element.asJsonObject, nextId++)?.let(records::add)
                                    parsed++
                                }
                                reader.endArray()
                            }
                            "timelineObjects" -> {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val element = JsonParser.parseReader(reader)
                                    if (element.isJsonObject) parseLegacy(element.asJsonObject, nextId++)?.let(records::add)
                                    parsed++
                                }
                                reader.endArray()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
        }
        return TimelineDataset(records.sortedBy { it.start }, parsed)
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
            val startPoint = parseCoordinates(activity.objectAt("start"))
            val endPoint = parseCoordinates(activity.objectAt("end"))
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

        val pathDistance = parsePathDistance(obj)
        if (pathDistance > 0.0) {
            return TimelineRecord(id, start, end, RecordKind.MOVEMENT, pathDistance)
        }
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
        "INFERRED_WORK" -> "Munkahely (becsült)"
        "SEARCHED_ADDRESS" -> "Keresett cím"
        "UNKNOWN", "UNSPECIFIED", "OTHER" -> null
        else -> null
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
        val startPoint = parseCoordinates(activity.objectAt("startLocation"))
        val endPoint = parseCoordinates(activity.objectAt("endLocation"))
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
        val path = obj.get("timelinePath")
        if (path == null || !path.isJsonArray) return 0.0
        val points = path.asJsonArray.mapNotNull { item ->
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

    private fun parseGeo(raw: String?): Pair<Double, Double>? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.removePrefix("geo:").trim().split(",")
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
}
