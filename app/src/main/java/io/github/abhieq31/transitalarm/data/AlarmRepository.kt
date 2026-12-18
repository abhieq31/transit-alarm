package io.github.abhieq31.transitalarm.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Stores alarms and active trips in a single private JSON file (app sandbox only,
 * never backed up). Writes are atomic so a crash mid-write can't corrupt data.
 */
object AlarmRepository {
    private const val TAG = "AlarmRepository"
    private const val FILE_NAME = "alarms.json"

    private lateinit var file: AtomicFile
    private val lock = Any()
    private var nextId = 1

    private val _alarms = MutableStateFlow<List<Alarm>>(emptyList())
    val alarms: StateFlow<List<Alarm>> = _alarms.asStateFlow()

    private val _trips = MutableStateFlow<Map<Int, Trip>>(emptyMap())
    val trips: StateFlow<Map<Int, Trip>> = _trips.asStateFlow()

    fun init(context: Context) = synchronized(lock) {
        if (::file.isInitialized) return
        file = AtomicFile(File(context.filesDir, FILE_NAME))
        load()
    }

    fun get(id: Int): Alarm? = _alarms.value.firstOrNull { it.id == id }

    fun trip(id: Int): Trip? = _trips.value[id]

    fun newId(): Int = synchronized(lock) { nextId++ .also { save() } }

    fun upsert(alarm: Alarm) = synchronized(lock) {
        val clean = alarm.sanitized()
        val list = _alarms.value.toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        if (idx >= 0) list[idx] = clean else list.add(clean)
        if (clean.id >= nextId) nextId = clean.id + 1
        _alarms.value = list
        save()
    }

    fun delete(id: Int) = synchronized(lock) {
        _alarms.value = _alarms.value.filterNot { it.id == id }
        _trips.value = _trips.value - id
        save()
    }

    fun setTrip(trip: Trip) = synchronized(lock) {
        if (get(trip.alarmId) == null) return
        _trips.value = _trips.value + (trip.alarmId to trip)
        save()
    }

    fun removeTrip(id: Int) = synchronized(lock) {
        if (id !in _trips.value) return
        _trips.value = _trips.value - id
        save()
    }

    private fun load() {
        if (!file.baseFile.exists()) return
        try {
            val raw = file.readFully()
            var needsMigration = false
            val jsonText = when {
                CipherEnvelope.isEncrypted(raw) -> {
                    String(EncryptedStore.decrypt(raw), Charsets.UTF_8)
                }
                raw.isNotEmpty() && raw[0] == '{'.code.toByte() -> {
                    needsMigration = true
                    String(raw, Charsets.UTF_8)
                }
                else -> return
            }
            val root = JSONObject(jsonText)
            val alarms = root.optJSONArray("alarms") ?: JSONArray()
            val list = (0 until alarms.length()).mapNotNull { i ->
                runCatching { Alarm.fromJson(alarms.getJSONObject(i)) }.getOrNull()
            }.distinctBy { it.id }
            val ids = list.map { it.id }.toSet()
            val tripsArr = root.optJSONArray("trips") ?: JSONArray()
            val trips = (0 until tripsArr.length()).mapNotNull { i ->
                runCatching { Trip.fromJson(tripsArr.getJSONObject(i)) }.getOrNull()
            }.filter { it.alarmId in ids }.associateBy { it.alarmId }
            nextId = maxOf(root.optInt("nextId", 1), (list.maxOfOrNull { it.id } ?: 0) + 1)
            _alarms.value = list
            _trips.value = trips
            if (needsMigration) save()
        } catch (e: Exception) {
            Log.e(TAG, "Could not read saved alarms (${e.javaClass.simpleName})")
        }
    }

    private fun save() {
        val root = JSONObject()
            .put("version", 1)
            .put("nextId", nextId)
            .put("alarms", JSONArray().apply { _alarms.value.forEach { put(it.toJson()) } })
            .put("trips", JSONArray().apply { _trips.value.values.forEach { put(it.toJson()) } })
        val out = file.startWrite()
        try {
            val encrypted = EncryptedStore.encrypt(root.toString().toByteArray(Charsets.UTF_8))
            out.write(encrypted)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            Log.e(TAG, "Could not save alarms (${e.javaClass.simpleName})")
        }
    }
}
