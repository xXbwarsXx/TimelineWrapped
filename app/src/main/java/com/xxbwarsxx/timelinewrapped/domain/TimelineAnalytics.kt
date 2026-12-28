package com.xxbwarsxx.timelinewrapped.domain

import com.xxbwarsxx.timelinewrapped.data.RecordKind
import com.xxbwarsxx.timelinewrapped.data.TimelineDataset
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class PeriodType(val label: String) { WEEK("Hét"), MONTH("Hónap"), YEAR("Év") }
data class ChartPoint(val label: String, val value: Double, val detailLabel: String = label)
data class ModeSummary(val key: String, val label: String, val distanceKm: Double, val tripCount: Int)
data class PlaceSummary(val key: String, val label: String, val visits: Int)

data class TimelineSummary(
    val period: PeriodType,
    val rangeStart: java.time.LocalDate,
    val rangeEnd: java.time.LocalDate,
    val distanceKm: Double,
    val tripCount: Int,
    val visitCount: Int,
    val placesCount: Int,
    val activeDays: Int,
    val travelMinutes: Long,
    val longestTripKm: Double,
    val busiestDay: String,
    val chart: List<ChartPoint>,
    val modes: List<ModeSummary>,
    val topPlaces: List<PlaceSummary>
)

object TimelineAnalytics {
    fun summarize(dataset: TimelineDataset, period: PeriodType, zone: ZoneId = ZoneId.systemDefault()): TimelineSummary? {
        val records = dataset.records
        if (records.isEmpty()) return null
        val latestDate = records.maxOf { it.start.atZone(zone).toLocalDate() }
        val rangeStart: java.time.LocalDate
        val rangeEnd: java.time.LocalDate
        when (period) {
            PeriodType.WEEK -> {
                rangeStart = latestDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                rangeEnd = rangeStart.plusDays(6)
            }
            PeriodType.MONTH -> {
                rangeStart = latestDate.withDayOfMonth(1)
                rangeEnd = rangeStart.plusMonths(1).minusDays(1)
            }
            PeriodType.YEAR -> {
                rangeStart = latestDate.withDayOfYear(1)
                rangeEnd = rangeStart.plusYears(1).minusDays(1)
            }
        }

        val firstInstant = rangeStart.atStartOfDay(zone).toInstant()
        val afterLastInstant = rangeEnd.plusDays(1).atStartOfDay(zone).toInstant()
        val selected = records.filter { !it.start.isBefore(firstInstant) && it.start.isBefore(afterLastInstant) }
        val movements = selected.filter { it.kind == RecordKind.MOVEMENT }
        val visits = selected.filter { it.kind == RecordKind.VISIT }
        val distanceKm = movements.sumOf { it.distanceMeters.coerceAtLeast(0.0) } / 1000.0

        val meaningfulVisits = visits.filter {
            it.placeId != null || !it.placeName.isNullOrBlank() ||
                (it.latitude != null && it.longitude != null)
        }
        val places = meaningfulVisits.groupBy { it.placeKey }.map { (key, items) ->
            val first = items.first()
            val coordinateLabel = if (first.latitude != null && first.longitude != null) {
                "%.4f, %.4f".format(Locale.US, first.latitude, first.longitude)
            } else null
            val readableName = first.placeName?.takeIf {
                it.isNotBlank() && it.uppercase(Locale.ROOT) !in setOf("UNKNOWN", "UNSPECIFIED", "OTHER")
            }
            PlaceSummary(key, readableName ?: coordinateLabel ?: "Látogatott hely", items.size)
        }.sortedByDescending { it.visits }.take(5)

        val activeDays = selected.map { it.start.atZone(zone).toLocalDate() }.distinct().size
        val busiestDate = movements.groupBy { it.start.atZone(zone).toLocalDate() }.maxByOrNull { it.value.size }?.key
        val hu = Locale("hu", "HU")
        val busiestDay = busiestDate?.dayOfWeek?.getDisplayName(TextStyle.FULL, hu)
            ?.replaceFirstChar { it.uppercase(hu) } ?: "–"

        val modes = movements.groupBy { normaliseMode(it.transportMode) }.map { (key, items) ->
            ModeSummary(
                key,
                modeInfo(key).first,
                items.sumOf { it.distanceMeters.coerceAtLeast(0.0) } / 1000.0,
                items.size
            )
        }.sortedByDescending { it.distanceKm }

        val chart = when (period) {
            PeriodType.WEEK -> {
                val labels = listOf("H", "K", "Sze", "Cs", "P", "Szo", "V")
                (0..6).map { offset ->
                    val date = rangeStart.plusDays(offset.toLong())
                    ChartPoint(
                        labels[offset],
                        movements.filter { it.start.atZone(zone).toLocalDate() == date }
                            .sumOf { it.distanceMeters } / 1000.0,
                        date.dayOfWeek.getDisplayName(TextStyle.FULL, hu).replaceFirstChar { it.uppercase(hu) }
                    )
                }
            }
            PeriodType.MONTH -> (0..4).map { bucket ->
                ChartPoint(
                    (bucket + 1).toString() + ". hét",
                    movements.filter { ((it.start.atZone(zone).dayOfMonth - 1) / 7) == bucket }
                        .sumOf { it.distanceMeters } / 1000.0,
                    (bucket + 1).toString() + ". hét a hónapban"
                )
            }
            PeriodType.YEAR -> {
                val labels = listOf("Jan", "Feb", "Már", "Ápr", "Máj", "Jún", "Júl", "Aug", "Szep", "Okt", "Nov", "Dec")
                (1..12).map { month ->
                    ChartPoint(
                        labels[month - 1],
                        movements.filter { it.start.atZone(zone).monthValue == month }
                            .sumOf { it.distanceMeters } / 1000.0,
                        java.time.Month.of(month).getDisplayName(TextStyle.FULL, hu)
                            .replaceFirstChar { it.uppercase(hu) }
                    )
                }
            }
        }

        return TimelineSummary(
            period, rangeStart, rangeEnd, distanceKm, movements.size, visits.size,
            meaningfulVisits.map { it.placeKey }.distinct().size, activeDays,
            movements.sumOf { it.durationMinutes },
            (movements.maxOfOrNull { it.distanceMeters } ?: 0.0) / 1000.0,
            busiestDay, chart, modes, places
        )
    }

    fun normaliseMode(raw: String): String {
        val value = raw.uppercase(Locale.ROOT)
        return when {
            "WALK" in value || "RUN" in value || "ON_FOOT" in value -> "WALK"
            "CYCL" in value || "BIKE" in value -> "BIKE"
            "BUS" in value -> "BUS"
            "TRAIN" in value || "RAIL" in value || "SUBWAY" in value || "TRAM" in value -> "TRAIN"
            "FERRY" in value || "BOAT" in value -> "WATER"
            "FLIGHT" in value || "AIR" in value -> "AIR"
            "VEHICLE" in value || "CAR" in value || "TAXI" in value || "MOTORCYCLE" in value -> "CAR"
            else -> "OTHER"
        }
    }

    fun modeInfo(key: String): Pair<String, String> = when (key) {
        "WALK" -> "Gyaloglás" to "walk"
        "BIKE" -> "Kerékpár" to "bike"
        "BUS" -> "Busz" to "bus"
        "TRAIN" -> "Vonat és kötöttpálya" to "train"
        "WATER" -> "Vízi közlekedés" to "water"
        "AIR" -> "Repülő" to "air"
        "CAR" -> "Autó" to "car"
        else -> "Egyéb" to "other"
    }
}
