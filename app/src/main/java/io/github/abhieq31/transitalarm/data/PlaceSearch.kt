package io.github.abhieq31.transitalarm.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

data class Place(val name: String, val latitude: Double, val longitude: Double)

/**
 * Place search using OpenStreetMap Nominatim, over HTTPS only with host allowlisting,
 * JSON Content-Type validation, redirect blocking, and in-memory LRU caching.
 */
object PlaceSearch {
    private const val MAX_BYTES = 512 * 1024
    private const val CACHE_SIZE = 32
    private val ALLOWED_HOSTS = setOf("nominatim.openstreetmap.org")

    private val COORD_REGEX = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""")
    private val GEO_REGEX = Regex("""geo:\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val OSM_REGEX = Regex("""#map=\d+(?:\.\d+)?/(-?\d+(?:\.\d+)?)/(-?\d+(?:\.\d+)?)""")
    private val GMAPS_AT_REGEX = Regex("""@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
    private val GMAPS_Q_REGEX = Regex("""[?&](?:q|query)=(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    private val cacheLock = Any()
    private val searchCache = lruMap<String, List<Place>>(CACHE_SIZE)
    private val reverseCache = lruMap<String, String>(CACHE_SIZE)

    fun clearCache() = synchronized(cacheLock) {
        searchCache.clear()
        reverseCache.clear()
    }

    /**
     * Offline parsing of coordinates from plain `"lat, lon"`, `geo:lat,lon`,
     * Google Maps links (`@lat,lon` or `?q=lat,lon`), or OpenStreetMap links (`#map=z/lat/lon`).
     */
    fun parseCoordinates(input: String): Place? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val match = COORD_REGEX.matchEntire(text)
            ?: GEO_REGEX.find(text)
            ?: OSM_REGEX.find(text)
            ?: GMAPS_AT_REGEX.find(text)
            ?: GMAPS_Q_REGEX.find(text)
            ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val label = String.format(Locale.US, "%.5f, %.5f", lat, lon)
        return Place(label, lat, lon)
    }

    suspend fun search(query: String, nearLat: Double?, nearLon: Double?, userAgent: String): List<Place> =
        withContext(Dispatchers.IO) {
            val q = stripUnsafeChars(query).trim().take(200)
            if (q.isEmpty()) return@withContext emptyList()
            parseCoordinates(q)?.let { return@withContext listOf(it) }

            val cacheKey = "${q.lowercase(Locale.US)}|${nearLat?.let { String.format(Locale.US, "%.2f", it) }}|${nearLon?.let { String.format(Locale.US, "%.2f", it) }}"
            synchronized(cacheLock) { searchCache[cacheKey] }?.let { return@withContext it }

            val sb = StringBuilder("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&q=")
                .append(URLEncoder.encode(q, "UTF-8"))
            if (nearLat != null && nearLon != null && nearLat.isFinite() && nearLon.isFinite()) {
                val d = 0.5
                sb.append(String.format(Locale.US, "&viewbox=%.5f,%.5f,%.5f,%.5f", nearLon - d, nearLat + d, nearLon + d, nearLat - d))
            }
            val body = fetchHttps(sb.toString(), userAgent)
            val arr = JSONArray(body)
            val places = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val lat = o.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
                val lon = o.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
                if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
                val name = stripUnsafeChars(o.optString("display_name")).trim().take(200)
                if (name.isEmpty()) return@mapNotNull null
                Place(name, lat, lon)
            }
            synchronized(cacheLock) { searchCache[cacheKey] = places }
            places
        }

    /** Best-effort reverse geocode for a tapped map point; returns null when offline or unavailable. */
    suspend fun reverse(lat: Double, lon: Double, userAgent: String): String? =
        withContext(Dispatchers.IO) {
            if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return@withContext null
            val cacheKey = String.format(Locale.US, "%.4f,%.4f", lat, lon)
            synchronized(cacheLock) { reverseCache[cacheKey] }?.let { return@withContext it }

            runCatching {
                val url = String.format(Locale.US, "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f", lat, lon)
                val obj = JSONObject(fetchHttps(url, userAgent))
                val name = stripUnsafeChars(obj.optString("name")).trim().take(120).takeIf { it.isNotBlank() }
                    ?: stripUnsafeChars(obj.optString("display_name")).trim().take(200).takeIf { it.isNotBlank() }
                if (name != null) {
                    synchronized(cacheLock) { reverseCache[cacheKey] = name }
                }
                name
            }.getOrNull()
        }

    private fun fetchHttps(url: String, userAgent: String): String {
        val parsed = URL(url)
        if (!parsed.protocol.equals("https", ignoreCase = true) ||
            parsed.host.lowercase(Locale.US) !in ALLOWED_HOSTS
        ) {
            throw IOException("Blocked search host")
        }
        val conn = parsed.openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Accept-Language", Locale.getDefault().toLanguageTag())
            if (conn.responseCode != 200) throw IOException("Request failed (HTTP ${conn.responseCode})")
            val contentType = conn.contentType?.lowercase(Locale.US) ?: ""
            if (!contentType.contains("application/json")) throw IOException("Unexpected response type")
            return conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw IOException("Response too large")
                }
                out.toString("UTF-8")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun <K, V> lruMap(maxSize: Int): MutableMap<K, V> =
        object : LinkedHashMap<K, V>(maxSize, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxSize
        }
}
