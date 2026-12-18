package io.github.abhieq31.transitalarm.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

data class Place(val name: String, val latitude: Double, val longitude: Double)

/**
 * Place search using OpenStreetMap Nominatim, over HTTPS only. Only the text you type
 * (and the visible map area, to rank nearby results first) is sent. Called on explicit
 * search, never as you type, per Nominatim's usage policy.
 */
object PlaceSearch {
    private const val MAX_BYTES = 512 * 1024
    private val COORD_REGEX = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""")

    /** Offline parsing of "lat, lon" or "lat lon" coordinates. Returns null if not valid coordinates. */
    fun parseCoordinates(input: String): Place? {
        val m = COORD_REGEX.matchEntire(input) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val label = String.format(Locale.US, "%.5f, %.5f", lat, lon)
        return Place(label, lat, lon)
    }

    suspend fun search(query: String, nearLat: Double?, nearLon: Double?, userAgent: String): List<Place> =
        withContext(Dispatchers.IO) {
            val q = query.trim().take(200)
            if (q.isEmpty()) return@withContext emptyList()
            parseCoordinates(q)?.let { return@withContext listOf(it) }
            val sb = StringBuilder("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&q=")
                .append(URLEncoder.encode(q, "UTF-8"))
            if (nearLat != null && nearLon != null) {
                val d = 0.5
                sb.append(String.format(Locale.US, "&viewbox=%.5f,%.5f,%.5f,%.5f", nearLon - d, nearLat + d, nearLon + d, nearLat - d))
            }
            val body = fetchHttps(sb.toString(), userAgent)
            val arr = JSONArray(body)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val lat = o.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
                val lon = o.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
                if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
                Place(o.optString("display_name").take(200), lat, lon)
            }
        }

    /** Best-effort reverse geocode for a tapped map point; returns null when offline or unavailable. */
    suspend fun reverse(lat: Double, lon: Double, userAgent: String): String? =
        withContext(Dispatchers.IO) {
            if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return@withContext null
            runCatching {
                val url = String.format(Locale.US, "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f", lat, lon)
                val obj = JSONObject(fetchHttps(url, userAgent))
                obj.optString("name").takeIf { it.isNotBlank() }?.take(120)
                    ?: obj.optString("display_name").takeIf { it.isNotBlank() }?.take(200)
            }.getOrNull()
        }

    private fun fetchHttps(url: String, userAgent: String): String {
        val conn = URL(url).openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept-Language", Locale.getDefault().toLanguageTag())
            if (conn.responseCode != 200) throw java.io.IOException("Request failed (HTTP ${conn.responseCode})")
            return conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw java.io.IOException("Response too large")
                }
                out.toString("UTF-8")
            }
        } finally {
            conn.disconnect()
        }
    }
}
