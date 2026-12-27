package com.hayday.autofarmer.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Point(val x: Int, val y: Int)

data class FarmConfig(
    val fields: List<Point> = emptyList(),
    val seed: Point? = null,
    val sickle: Point? = null,
    val growMs: Long = 125_000L,
    val pollMs: Long = 20_000L,
    val tapDelayMs: Long = 300L,
    val sellAfterHarvest: Boolean = false
) {
    fun save(context: Context) {
        val obj = JSONObject()
        val array = JSONArray()
        fields.forEach { array.put(JSONArray().put(it.x).put(it.y)) }
        obj.put("fields", array)
        obj.put("seed", seed?.let { JSONArray().put(it.x).put(it.y) } ?: JSONObject.NULL)
        obj.put("sickle", sickle?.let { JSONArray().put(it.x).put(it.y) } ?: JSONObject.NULL)
        obj.put("growMs", growMs)
        obj.put("pollMs", pollMs)
        obj.put("tapDelayMs", tapDelayMs)
        obj.put("sellAfterHarvest", sellAfterHarvest)
        context.getSharedPreferences("farm", Context.MODE_PRIVATE).edit().putString("config", obj.toString()).apply()
    }

    companion object {
        fun load(context: Context): FarmConfig {
            return try {
            val raw = context.getSharedPreferences("farm", Context.MODE_PRIVATE).getString("config", null)
                ?: return FarmConfig()
            val obj = JSONObject(raw)
            val fieldsJson = obj.optJSONArray("fields") ?: JSONArray()
            val fields = (0 until fieldsJson.length()).mapNotNull { i ->
                val p = fieldsJson.optJSONArray(i) ?: return@mapNotNull null
                if (p.length() < 2) null else Point(p.getInt(0), p.getInt(1))
            }
            fun readPoint(key: String): Point? {
                val p = obj.optJSONArray(key) ?: return null
                return if (p.length() >= 2) Point(p.getInt(0), p.getInt(1)) else null
            }
            FarmConfig(fields, readPoint("seed"), readPoint("sickle"), obj.optLong("growMs", 125_000L),
                obj.optLong("pollMs", 20_000L), obj.optLong("tapDelayMs", 300L), obj.optBoolean("sellAfterHarvest", false))
        } catch (_: Exception) { FarmConfig() }
        }
    }
}
