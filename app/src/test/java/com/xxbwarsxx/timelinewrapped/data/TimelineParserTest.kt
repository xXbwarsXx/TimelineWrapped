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

    @Test
    fun parsesDegreeSymbolsRoutePathsAndGoogleProfileWithoutDoubleCounting() {
        val file = temporaryFolder.newFile("Timeline-degrees.json")
        file.writeText(
            """{
              "semanticSegments": [
                {
                  "startTime":"2026-01-01T08:00:00+01:00",
                  "endTime":"2026-01-01T08:15:00+01:00",
                  "visit":{"topCandidate":{
                    "placeId":"place-home",
                    "semanticType":"INFERRED_HOME",
                    "placeLocation":{"latLng":"47.5300°, 21.6300°"}
                  }}
                },
                {
                  "startTime":"2026-01-01T08:15:00+01:00",
                  "endTime":"2026-01-01T08:25:00+01:00",
                  "timelinePath":[
                    {"point":"47.5300°, 21.6300°","time":"2026-01-01T08:15:00+01:00"},
                    {"point":"47.5310°, 21.6310°","time":"2026-01-01T08:25:00+01:00"}
                  ]
                },
                {
                  "startTime":"2026-01-01T08:25:00+01:00",
                  "endTime":"2026-01-01T08:40:00+01:00",
                  "activity":{
                    "start":{"latLng":"47.5310°, 21.6310°"},
                    "end":{"latLng":"47.5320°, 21.6320°"},
                    "distanceMeters":1200,
                    "topCandidate":{"type":"WALKING"}
                  }
                },
                {
                  "startTime":"2026-01-02T09:00:00+01:00",
                  "endTime":"2026-01-02T11:00:00+01:00",
                  "timelineMemory":{"trip":{"distanceFromOriginKms":100,"destinations":[{"identifier":{"placeId":"destination"}}]}}
                }
              ],
              "userLocationProfile":{
                "frequentPlaces":[
                  {"placeId":"place-home","placeLocation":"47.5300°, 21.6300°","label":"HOME"}
                ],
                "frequentTrips":[
                  {
                    "waypointIds":["place-home","place-work"],
                    "modeDistribution":[{"mode":"WALKING","rate":0.7}],
                    "startTimeMinutes":3362,
                    "endTimeMinutes":3380,
                    "durationMinutes":18,
                    "confidence":0.9,
                    "commuteDirection":"COMMUTE_DIRECTION_HOME_TO_WORK"
                  }
                ],
                "persona":{"travelModeAffinities":[{"mode":"WALKING","affinity":0.4}]}
              },
              "rawSignals":[{"wifiScan":{"devicesRecords":[{"mac":123456,"rawRssi":-70}]}}]
            }"""
        )

        val dataset = TimelineParser.parse(file)
        assertEquals(2, dataset.records.size)
        assertEquals(1, dataset.routePaths.size)
        assertEquals(2, dataset.routePaths.single().points.size)
        assertEquals(47.53, dataset.records.first().latitude!!, 0.0001)
        assertEquals(21.63, dataset.records.first().longitude!!, 0.0001)
        assertEquals(47.531, dataset.routePaths.single().points.last().latitude, 0.0001)
        assertEquals(1, dataset.profile.frequentPlaces.size)
        assertEquals("HOME", dataset.profile.frequentPlaces.single().label)
        assertEquals(1, dataset.profile.frequentTrips.size)
        assertEquals(18, dataset.profile.frequentTrips.single().durationMinutes)
        assertEquals(1, dataset.profile.travelModeAffinities.size)
        assertEquals(1, dataset.journeyMemories.size)
        assertEquals(100.0, dataset.journeyMemories.single().distanceFromOriginKm, 0.001)
    }
}
