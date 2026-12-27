package com.hayday.autofarmer.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class FarmProfile(
    val id: String = UUID.randomUUID().toString(),
    val farmName: String,
    val supercellLabel: String,
    val growSeconds: Int = 125,
    val fieldCount: Int = 0,
    val lastCycleAt: Long = 0L,
    val fieldPoints: List<Point> = emptyList(),
    val seedPoint: Point? = null,
    val sicklePoint: Point? = null
)

/** Stores local labels and per-farm preferences only. Never store Supercell ID credentials or codes. */
object FarmProfileStore {
    private const val PREFS = "multi_farm"
    private const val KEY = "profiles"
    private const val CYCLE_KEY = "cycle_index"

    fun load(context: Context): List<FarmProfile> = try {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("farmName").trim()
            if (name.isBlank()) return@mapNotNull null
            FarmProfile(
                id = item.optString("id", UUID.randomUUID().toString()),
                farmName = name,
                supercellLabel = item.optString("supercellLabel", "").trim(),
                growSeconds = item.optInt("growSeconds", 125).coerceIn(30, 3600),
                fieldCount = item.optInt("fieldCount", 0).coerceAtLeast(0),
                lastCycleAt = item.optLong("lastCycleAt", 0L),
                fieldPoints = item.optJSONArray("fieldPoints")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        val xy = arr.optJSONArray(i) ?: return@mapNotNull null
                        if (xy.length() < 2) null else Point(xy.optInt(0), xy.optInt(1))
                    }
                } ?: emptyList(),
                seedPoint = item.optJSONArray("seedPoint")?.let { xy -> if (xy.length() >= 2) Point(xy.optInt(0), xy.optInt(1)) else null },
                sicklePoint = item.optJSONArray("sicklePoint")?.let { xy -> if (xy.length() >= 2) Point(xy.optInt(0), xy.optInt(1)) else null }
            )
        }
    } catch (_: Exception) { emptyList() }

    fun save(context: Context, profiles: List<FarmProfile>) {
        val array = JSONArray()
        profiles.forEach { p ->
            array.put(JSONObject()
                .put("id", p.id)
                .put("farmName", p.farmName)
                .put("supercellLabel", p.supercellLabel)
                .put("growSeconds", p.growSeconds)
                .put("fieldCount", p.fieldCount)
                .put("lastCycleAt", p.lastCycleAt)
                .put("fieldPoints", JSONArray().also { a -> p.fieldPoints.forEach { a.put(JSONArray().put(it.x).put(it.y)) } })
                .put("seedPoint", p.seedPoint?.let { JSONArray().put(it.x).put(it.y) } ?: JSONObject.NULL)
                .put("sicklePoint", p.sicklePoint?.let { JSONArray().put(it.x).put(it.y) } ?: JSONObject.NULL))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    fun loadCycleIndex(context: Context): Int = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(CYCLE_KEY, 0)
    fun saveCycleIndex(context: Context, index: Int) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(CYCLE_KEY, index).apply()
}
