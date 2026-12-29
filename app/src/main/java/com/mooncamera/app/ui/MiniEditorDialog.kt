package com.mooncamera.app.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mooncamera.app.camera.BurstProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

private enum class CropAspect(val label: String, val ratio: Float?) {
    ORIG("Original", null),
    SQUARE("1:1", 1f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    WIDE_16_9("16:9", 16f / 9f),
    CINE_21_9("21:9", 21f / 9f)
}

@Composable
fun MiniEditorDialog(
    photoUri: Uri,
    onDismiss: () -> Unit,
    onSaved: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    // Bitmap con crop + Nitidez/Anti-Halo horneados. Luz/Contraste/Color NUNCA se hornean aquí:
    // se aplican en vivo vía ColorFilter en GPU (cero lag arrastrando sliders).
    var effectsBitmap by remember { mutableStateOf<Bitmap?>(null) }
    // Se recicla con dos generaciones de margen para no reciclar un bitmap aún dibujado.
    var staleEffects by remember { mutableStateOf<Bitmap?>(null) }

    var exposure by remember { mutableFloatStateOf(0f) }       // -80..80
    var contrast by remember { mutableFloatStateOf(1f) }       // 0.6..1.8
    var saturation by remember { mutableFloatStateOf(1f) }     // 0.0..1.8
    var applySharpen by remember { mutableStateOf(false) }
    var applyAntiHalo by remember { mutableStateOf(false) }
    var cropAspect by remember { mutableStateOf(CropAspect.ORIG) }
    var showingOriginal by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(photoUri) {
        originalBitmap = withContext(Dispatchers.IO) {
            loadEditableBitmap(context, photoUri, maxDim = 1400)
        }
    }

    // Render real de Bitmap SOLO cuando cambian crop / Nitidez / Anti-Halo (efectos no-GPU).
    // Al soltar los sliders no hay que renderizar nada: el color ya es GPU-live.
    LaunchedEffect(originalBitmap, applySharpen, applyAntiHalo, cropAspect) {
        val base = originalBitmap ?: return@LaunchedEffect
        val rendered = if (applySharpen || applyAntiHalo || cropAspect != CropAspect.ORIG) {
            withContext(Dispatchers.Default) {
                renderEffectsPreview(base, applyAntiHalo, applySharpen, cropAspect)
            }
        } else {
            null
        }
        staleEffects?.let { if (!it.isRecycled) it.recycle() }
        staleEffects = effectsBitmap?.takeIf { it !== rendered }
        effectsBitmap = rendered
    }

    // Filtro GPU compartido por todo el pipeline de color en vivo (Compose ColorFilter).
    val liveColorFilter = remember(exposure, contrast, saturation) {
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix(
                buildColorMatrix(exposure, contrast, saturation).array
            )
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                    Text(
                        text = if (showingOriginal) "ORIGINAL" else "Mini-Editor (Mantén para comparar)",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        enabled = !isSaving && originalBitmap != null,
                        onClick = {
                            isSaving = true
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) {
                                    val full = loadEditableBitmap(context, photoUri, maxDim = 4096)
                                        ?: return@withContext null
                                    val edited = renderEdit(
                                        full, exposure, contrast, saturation, applySharpen, applyAntiHalo, cropAspect
                                    )
                                    val uri = exportCleanJpeg(context, edited)
                                    edited.recycle()
                                    if (full !== edited) full.recycle()
                                    uri
                                }
                                isSaving = false
                                if (saved != null) {
                                    Toast.makeText(context, "Editada sin GPS/EXIF en Galería", Toast.LENGTH_SHORT).show()
                                    onSaved(saved)
                                }
                            }
                        }
                    ) {
                        Text(if (isSaving) "..." else "Exportar")
                    }
                }

                // Preview Canvas (hold to compare Before/After)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    showingOriginal = true
                                    tryAwaitRelease()
                                    showingOriginal = false
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (showingOriginal) {
                        originalBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Original",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        val base = effectsBitmap ?: originalBitmap
                        if (base != null) {
                            val ratio = cropAspect.ratio
                            Image(
                                bitmap = base.asImageBitmap(),
                                contentDescription = "Preview",
                                contentScale = if (ratio != null) ContentScale.Crop else ContentScale.Fit,
                                colorFilter = liveColorFilter,
                                modifier = if (ratio != null) {
                                    Modifier
                                        .fillMaxSize()
                                        .aspectRatio(ratio)
                                } else {
                                    Modifier.fillMaxSize()
                                }
                            )
                        }
                    }
                }

                // Quick Action Toggles + Crop Aspect
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorChip("Anti-Halo", applyAntiHalo) { applyAntiHalo = !applyAntiHalo }
                    Spacer(modifier = Modifier.width(6.dp))
                    EditorChip("Nitidez", applySharpen) { applySharpen = !applySharpen }
                    Spacer(modifier = Modifier.width(10.dp))
                    CropAspect.entries.forEach { aspect ->
                        EditorChip(aspect.label, cropAspect == aspect) { cropAspect = aspect }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                EditorSlider("Luz", exposure, -80f..80f) { exposure = it }
                EditorSlider("Contraste", contrast, 0.6f..1.8f) { contrast = it }
                EditorSlider("Color", saturation, 0f..1.8f) { saturation = it }
            }
        }
    }
}

@Composable
private fun EditorChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color.Black else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun EditorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            modifier = Modifier.width(64.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f).height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

/**
 * Matriz de color compartida por el preview en GPU (ColorMatrixColorFilter) y el export.
 */
private fun buildColorMatrix(exposure: Float, contrast: Float, saturation: Float): ColorMatrix {
    val cm = ColorMatrix().apply { setSaturation(saturation) }
    val t = 128f * (1f - contrast) + exposure
    cm.postConcat(
        ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, t,
                0f, contrast, 0f, 0f, t,
                0f, 0f, contrast, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
    return cm
}

/**
 * Center-crop reutilizable. Devuelve [src] intacto cuando el aspecto es ORIG.
 */
private fun cropToAspect(src: Bitmap, aspect: CropAspect): Bitmap {
    val targetRatio = aspect.ratio ?: return src
    val w = src.width
    val h = src.height
    val currentRatio = w.toFloat() / h
    return if (currentRatio > targetRatio) {
        val newW = (h * targetRatio).roundToInt().coerceIn(1, w)
        Bitmap.createBitmap(src, (w - newW) / 2, 0, newW, h)
    } else {
        val newH = (w / targetRatio).roundToInt().coerceIn(1, h)
        Bitmap.createBitmap(src, 0, (h - newH) / 2, w, newH)
    }
}

/**
 * Preview asíncrono SOLO con los efectos no-GPU (crop + Anti-Halo + Nitidez).
 * Nunca recicla ni muta [src] (puede ser el bitmap original en pantalla).
 */
private fun renderEffectsPreview(
    src: Bitmap,
    antiHalo: Boolean,
    sharpen: Boolean,
    cropAspect: CropAspect
): Bitmap {
    var out = cropToAspect(src, cropAspect)
    if (antiHalo) {
        val cleaned = BurstProcessor.removeChromaticHalo(out)
        if (cleaned !== out && out !== src) out.recycle()
        out = cleaned
    }
    if (sharpen) {
        val sharp = BurstProcessor.enhanceMoonDetail(out)
        if (sharp !== out && out !== src) out.recycle()
        out = sharp
    }
    return out
}

/**
 * Render final completo (crop + color + efectos). Se usa al exportar a resolución completa.
 */
private fun renderEdit(
    src: Bitmap,
    exposure: Float,
    contrast: Float,
    saturation: Float,
    sharpen: Boolean,
    antiHalo: Boolean,
    cropAspect: CropAspect
): Bitmap {
    val cropped = cropToAspect(src, cropAspect)

    val out = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint().apply {
        colorFilter = ColorMatrixColorFilter(buildColorMatrix(exposure, contrast, saturation))
    }
    canvas.drawBitmap(cropped, 0f, 0f, paint)
    if (cropped !== src) cropped.recycle()

    var finalBmp = out
    if (antiHalo) {
        val cleaned = BurstProcessor.removeChromaticHalo(finalBmp)
        if (cleaned !== finalBmp) finalBmp.recycle()
        finalBmp = cleaned
    }
    if (sharpen) {
        val sharp = BurstProcessor.enhanceMoonDetail(finalBmp)
        if (sharp !== finalBmp) finalBmp.recycle()
        finalBmp = sharp
    }
    return finalBmp
}

private fun loadEditableBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                if (w > maxDim || h > maxDim) {
                    val scale = maxDim.toFloat() / maxOf(w, h)
                    decoder.setTargetSize((w * scale).roundToInt(), (h * scale).roundToInt())
                }
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    } catch (_: Exception) {
        null
    }
}

private fun exportCleanJpeg(context: Context, bitmap: Bitmap): Uri? {
    val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "EDIT_PIX_$name")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CameraPix")
        }
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    context.contentResolver.openOutputStream(uri)?.use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 98, out)
    }
    return uri
}
