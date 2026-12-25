package com.mooncamera.app.model

import android.content.Context
import android.hardware.camera2.params.RggbChannelVector
import org.json.JSONArray
import org.json.JSONObject

enum class CameraMode(val label: String) {
    PHOTO("Foto"),
    PRO("Pro"),
    MOON("Luna"),
    VIDEO("Video"),
    PORTRAIT("Retrato"),
    PANORAMA("Pano"),
    LONG_EXP("Larga Exp"),
    SCANNER("Escáner")
}

enum class GridType(val label: String) {
    NONE("Sin guía"),
    THIRDS("Tercios"),
    CROSSHAIR("Cruz + Luna")
}

enum class TimerOption(val seconds: Int, val label: String) {
    OFF(0, "0s"),
    TWO(2, "2s"),
    FIVE(5, "5s")
}

enum class LongExpStyle(val label: String) {
    SILKY_WATER("Agua Sedosa"),
    LIGHT_TRAILS("Estelas Luz"),
    ERASE_CROWD("Borrar Gente")
}

enum class BokehStyle(val label: String) {
    CIRCULAR("Circular"),
    ANAMORPHIC("Anamórfico")
}

enum class VideoFps(val fps: Int, val label: String) {
    FPS_24(24, "24fps"),
    FPS_30(30, "30fps"),
    FPS_60(60, "60fps")
}

data class CameraPreset(
    val name: String,
    val shutterIndex: Int,
    val iso: Int,
    val kelvin: Int, // 0 = Auto WB
    val manualFocus: Boolean,
    val focusDistance: Float
)

object PresetStorage {
    private const val PREFS_NAME = "camera_pix_prefs"
    private const val KEY_PRESETS = "saved_presets"
    private const val KEY_HIDDEN_MODES = "hidden_modes"

    val defaultPresets = listOf(
        CameraPreset("Luna (Looney 11)", shutterIndex = 2, iso = 100, kelvin = 5200, manualFocus = true, focusDistance = 0.0f),
        CameraPreset("Noche Ciudad", shutterIndex = 5, iso = 800, kelvin = 4200, manualFocus = false, focusDistance = 0.0f),
        CameraPreset("Deporte / Acción", shutterIndex = 0, iso = 400, kelvin = 0, manualFocus = false, focusDistance = 0.0f)
    )

    fun loadPresets(context: Context): List<CameraPreset> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PRESETS, null) ?: return defaultPresets
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        CameraPreset(
                            name = obj.getString("name"),
                            shutterIndex = obj.getInt("shutterIndex"),
                            iso = obj.getInt("iso"),
                            kelvin = obj.getInt("kelvin"),
                            manualFocus = obj.getBoolean("manualFocus"),
                            focusDistance = obj.getDouble("focusDistance").toFloat()
                        )
                    )
                }
            }.ifEmpty { defaultPresets }
        } catch (_: Exception) {
            defaultPresets
        }
    }

    fun savePresets(context: Context, presets: List<CameraPreset>) {
        val arr = JSONArray()
        presets.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("name", p.name)
                    put("shutterIndex", p.shutterIndex)
                    put("iso", p.iso)
                    put("kelvin", p.kelvin)
                    put("manualFocus", p.manualFocus)
                    put("focusDistance", p.focusDistance.toDouble())
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESETS, arr.toString())
            .apply()
    }

    fun loadHiddenModes(context: Context): Set<CameraMode> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getStringSet(KEY_HIDDEN_MODES, emptySet()) ?: emptySet()
        return raw.mapNotNull { name -> CameraMode.entries.find { it.name == name } }.toSet()
    }

    fun saveHiddenModes(context: Context, hidden: Set<CameraMode>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_HIDDEN_MODES, hidden.map { it.name }.toSet())
            .apply()
    }
}

/**
 * Converts a color temperature in Kelvin (2500K..8000K) to Camera2 RGGB channel gains.
 */
fun kelvinToRggb(kelvin: Int): RggbChannelVector {
    val temp = (kelvin.coerceIn(2500, 8000)) / 100.0f
    val red = if (temp <= 66f) 255f else {
        (329.69873f * Math.pow((temp - 60f).toDouble(), -0.13320476)).toFloat().coerceIn(0f, 255f)
    }
    val green = if (temp <= 66f) {
        (99.4708f * kotlin.math.ln(temp.toDouble()) - 161.11957).toFloat().coerceIn(0f, 255f)
    } else {
        (288.12216f * Math.pow((temp - 60f).toDouble(), -0.07551485)).toFloat().coerceIn(0f, 255f)
    }
    val blue = if (temp >= 66f) 255f else if (temp <= 19f) 0f else {
        (138.51773f * kotlin.math.ln((temp - 10f).toDouble()) - 305.0448).toFloat().coerceIn(0f, 255f)
    }

    // Normalize white-balance gains relative to green (1.0f) so ~6500K-6600K is neutral (1, 1, 1, 1)
    val rGain = (green / red.coerceAtLeast(1f)).coerceIn(0.5f, 4.0f)
    val bGain = (green / blue.coerceAtLeast(1f)).coerceIn(0.5f, 4.0f)
    return RggbChannelVector(rGain, 1.0f, 1.0f, bGain)
}
