package com.mooncamera.app.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata

data class CameraInspectorInfo(
    val cameraId: String,
    val facing: String,
    val hardwareLevel: String,
    val focalLengths: String,
    val isoRange: String,
    val exposureRangeMs: String,
    val supportsRaw: Boolean,
    val supportsDepth: Boolean,
    val supportsManualAe: Boolean,
    val minFocusDistance: Float,
    val maxDigitalZoom: Float
)

fun inspectAllCameras(context: Context): List<CameraInspectorInfo> {
    val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    return manager.cameraIdList.mapNotNull { id ->
        try {
            val c = manager.getCameraCharacteristics(id)
            val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "Trasera"
                CameraCharacteristics.LENS_FACING_FRONT -> "Frontal"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "Externa"
                else -> "Desconocida"
            }
            val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "?"
            }
            val focals = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.joinToString(", ") { "${it}mm" } ?: "N/A"
            val iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                ?.let { "${it.lower} – ${it.upper}" } ?: "N/A"
            val exp = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                ?.let { "${it.lower / 1_000_000.0}ms – ${it.upper / 1_000_000.0}ms" } ?: "N/A"
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
            val supportsDepth = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)
            val aeModes = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES) ?: IntArray(0)
            val supportsManualAe = aeModes.contains(CameraMetadata.CONTROL_AE_MODE_OFF)
            val minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val maxZoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f

            CameraInspectorInfo(
                cameraId = id,
                facing = facing,
                hardwareLevel = level,
                focalLengths = focals,
                isoRange = iso,
                exposureRangeMs = exp,
                supportsRaw = supportsRaw,
                supportsDepth = supportsDepth,
                supportsManualAe = supportsManualAe,
                minFocusDistance = minFocus,
                maxDigitalZoom = maxZoom
            )
        } catch (_: Exception) {
            null
        }
    }
}
