package com.xxbwarsxx.timelinewrapped.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Resolves a Google Place ID to a human-readable Hungarian address.
 * Requests are only made after the user explicitly starts the lookup in the map screen.
 */
object GooglePlaceResolver {
    fun resolveAddress(placeId: String, apiKey: String): String? {
        require(placeId.isNotBlank()) { "Hiányzó Google Place ID." }
        require(apiKey.isNotBlank()) { "Add meg a Google Maps API-kulcsot." }

        val encodedId = URLEncoder.encode(placeId, StandardCharsets.UTF_8.name())
        val url = URL("https://geocode.googleapis.com/v4/geocode/places/$encodedId?languageCode=hu")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Goog-Api-Key", apiKey)
            setRequestProperty("X-Goog-FieldMask", "formattedAddress")
            setRequestProperty("User-Agent", "TimelineWrapped/0.5.0 (Android)")
        }

        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty()
                throw IOException(
                    if (detail.isNotBlank()) "Google Geocoding API ($status): $detail"
                    else "Google Geocoding API hiba: HTTP $status"
                )
            }
            return JSONObject(body).optString("formattedAddress").trim().takeIf { it.isNotBlank() }
        } finally {
            connection.disconnect()
        }
    }
}
