package com.dsx.android.data

import android.content.Context
import com.dsx.android.protocol.TriggerConfig
import com.dsx.android.protocol.TriggerMode
import org.json.JSONArray
import org.json.JSONObject

class ProfileStorage(context: Context) {

    private val prefs = context.getSharedPreferences("dsx_profiles_v1", Context.MODE_PRIVATE)

    fun loadCustomProfiles(): List<DsxProfile> {
        val raw = prefs.getString(KEY_CUSTOM_PROFILES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(parseProfile(obj))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomProfiles(profiles: List<DsxProfile>) {
        val arr = JSONArray()
        profiles.forEach { arr.put(serializeProfile(it)) }
        prefs.edit().putString(KEY_CUSTOM_PROFILES, arr.toString()).apply()
    }

    private fun serializeProfile(p: DsxProfile): JSONObject {
        return JSONObject().apply {
            put("id", p.id)
            put("name", p.name)
            put("subtitle", p.subtitle)
            put("accentHex", p.accentHex)
            put("leftTrigger", serializeTrigger(p.leftTrigger))
            put("rightTrigger", serializeTrigger(p.rightTrigger))
            put("r", p.lightbarRed)
            put("g", p.lightbarGreen)
            put("b", p.lightbarBlue)
            put("anim", p.lightbarAnimation.name)
            put("playerLeds", p.playerLeds)
            put("audioSens", p.audioSensitivity.toDouble())
            put("audioGate", p.audioThreshold.toDouble())
        }
    }

    private fun parseProfile(obj: JSONObject): DsxProfile {
        val animName = obj.optString("anim", LightbarAnimationMode.STATIC.name)
        val anim = runCatching { LightbarAnimationMode.valueOf(animName) }
            .getOrDefault(LightbarAnimationMode.STATIC)
        return DsxProfile(
            id = obj.getString("id"),
            name = obj.getString("name"),
            subtitle = obj.optString("subtitle", "Пользовательский профиль"),
            category = ProfileCategory.CUSTOM,
            accentHex = obj.optLong("accentHex", 0xFF2979FF),
            isBuiltIn = false,
            leftTrigger = parseTrigger(obj.optJSONObject("leftTrigger")),
            rightTrigger = parseTrigger(obj.optJSONObject("rightTrigger")),
            lightbarRed = obj.optInt("r", 0),
            lightbarGreen = obj.optInt("g", 120),
            lightbarBlue = obj.optInt("b", 255),
            lightbarAnimation = anim,
            playerLeds = obj.optInt("playerLeds", 0x04),
            audioSensitivity = obj.optDouble("audioSens", 1.5).toFloat(),
            audioThreshold = obj.optDouble("audioGate", 0.08).toFloat()
        )
    }

    private fun serializeTrigger(t: TriggerConfig): JSONObject {
        return JSONObject().apply {
            put("mode", t.mode.name)
            put("start", t.startPosition)
            put("end", t.endPosition)
            put("force", t.force)
            put("freq", t.frequency)
        }
    }

    private fun parseTrigger(obj: JSONObject?): TriggerConfig {
        if (obj == null) return TriggerConfig()
        val mode = runCatching { TriggerMode.valueOf(obj.optString("mode", TriggerMode.OFF.name)) }
            .getOrDefault(TriggerMode.OFF)
        return TriggerConfig(
            mode = mode,
            startPosition = obj.optInt("start", 32),
            endPosition = obj.optInt("end", 140),
            force = obj.optInt("force", 220),
            frequency = obj.optInt("freq", 25)
        )
    }

    companion object {
        private const val KEY_CUSTOM_PROFILES = "custom_profiles_json"
    }
}
