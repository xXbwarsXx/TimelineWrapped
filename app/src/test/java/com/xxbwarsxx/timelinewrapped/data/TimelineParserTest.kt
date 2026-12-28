package com.xxbwarsxx.timelinewrapped.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TimelineParserTest {
    @Rule @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun parsesGeoPrimitiveAndNormalisesGooglePlaceTypes() {
        val file = temporaryFolder.newFile("Timeline.json")
        file.writeText(
            """{"semanticSegments":[
              {"startTime":"2026-01-01T10:00:00Z","endTime":"2026-01-01T11:00:00Z",
               "visit":{"topCandidate":{"name":"INFERRED_HOME","semanticType":"INFERRED_HOME","placeLocation":"geo:47.5300,21.6300"}}},
              {"startTime":"2026-01-02T10:00:00Z","endTime":"2026-01-02T11:00:00Z",
               "visit":{"topCandidate":{"semanticType":"UNKNOWN","placeLocation":"geo:47.5400,21.6400"}}}
            ]}"""
        )

        val dataset = TimelineParser.parse(file)
        assertEquals(2, dataset.records.size)
        val home = dataset.records[0]
        assertEquals("Otthon (becsült)", home.placeName)
        assertNotNull(home.latitude)
        assertEquals(47.53, home.latitude!!, 0.0001)
        assertEquals(21.63, home.longitude!!, 0.0001)

        val unknown = dataset.records[1]
        assertNull(unknown.placeName)
        assertEquals(47.54, unknown.latitude!!, 0.0001)
    }
}
