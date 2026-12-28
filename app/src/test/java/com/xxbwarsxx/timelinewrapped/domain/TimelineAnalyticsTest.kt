package com.xxbwarsxx.timelinewrapped.domain

import com.xxbwarsxx.timelinewrapped.data.RecordKind
import com.xxbwarsxx.timelinewrapped.data.TimelineDataset
import com.xxbwarsxx.timelinewrapped.data.TimelineRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TimelineAnalyticsTest {
    @Test
    fun yearlySummaryAggregatesDistanceVisitsAndTransport() {
        val data = TimelineDataset(
            listOf(
                TimelineRecord(1, Instant.parse("2025-03-10T08:00:00Z"), Instant.parse("2025-03-10T08:30:00Z"),
                    RecordKind.MOVEMENT, 12_500.0, "IN_PASSENGER_VEHICLE"),
                TimelineRecord(2, Instant.parse("2025-03-10T09:00:00Z"), Instant.parse("2025-03-10T09:10:00Z"),
                    RecordKind.VISIT, placeId = "place-1", placeName = "Teszt hely")
            ),
            2
        )
        val summary = TimelineAnalytics.summarize(data, PeriodType.YEAR, ZoneId.of("UTC"))
        assertNotNull(summary)
        assertEquals(12.5, summary!!.distanceKm, 0.001)
        assertEquals(1, summary.tripCount)
        assertEquals(1, summary.visitCount)
        assertEquals(1, summary.placesCount)
        assertEquals(30L, summary.travelMinutes)
        assertEquals("Autó", summary.modes.first().label)
    }

    @Test
    fun emptyDatasetReturnsNull() {
        assertEquals(null, TimelineAnalytics.summarize(TimelineDataset(emptyList(), 0), PeriodType.YEAR))
    }
}
