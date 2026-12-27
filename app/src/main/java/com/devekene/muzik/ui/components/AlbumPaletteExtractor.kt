package com.devekene.muzik.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AlbumAdaptivePalette(
    val accent: Color,
    val secondary: Color
)

object AlbumPaletteExtractor {

    private val cache = LruCache<String, AlbumAdaptivePalette>(48)

    suspend fun extract(
        context: Context,
        albumArtUri: String?,
        fallbackAccent: Color,
        fallbackSecondary: Color
    ): AlbumAdaptivePalette {
        if (albumArtUri.isNullOrBlank()) {
            return AlbumAdaptivePalette(fallbackAccent, fallbackSecondary)
        }
        cache.get(albumArtUri)?.let { return it }

        return withContext(Dispatchers.IO) {
            val extracted = runCatching {
                val uri = Uri.parse(albumArtUri)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 8
                }
                val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                } ?: return@runCatching null

                val width = bmp.width
                val height = bmp.height
                val stepX = (width / 16).coerceAtLeast(1)
                val stepY = (height / 16).coerceAtLeast(1)

                var bestScore = -1f
                var bestColor = AndroidColor.rgb(217, 78, 40)
                var secondColor = AndroidColor.rgb(20, 122, 114)
                val hsv = FloatArray(3)

                for (y in 0 until height step stepY) {
                    for (x in 0 until width step stepX) {
                        val px = bmp.getPixel(x, y)
                        if (AndroidColor.alpha(px) < 180) continue
                        AndroidColor.colorToHSV(px, hsv)
                        val sat = hsv[1]
                        val v = hsv[2]
                        val score = sat * 1.4f + (1f - kotlin.math.abs(v - 0.62f)) * 0.8f
                        if (score > bestScore && v > 0.22f && v < 0.94f) {
                            secondColor = bestColor
                            bestScore = score
                            bestColor = px
                        }
                    }
                }
                bmp.recycle()

                // Normalize extracted colors so they stay vibrant and legible
                AndroidColor.colorToHSV(bestColor, hsv)
                hsv[1] = hsv[1].coerceIn(0.45f, 0.88f)
                hsv[2] = hsv[2].coerceIn(0.48f, 0.86f)
                val primaryAdapted = Color(AndroidColor.HSVToColor(hsv))

                AndroidColor.colorToHSV(secondColor, hsv)
                hsv[1] = hsv[1].coerceIn(0.35f, 0.80f)
                hsv[2] = hsv[2].coerceIn(0.38f, 0.78f)
                val secondaryAdapted = Color(AndroidColor.HSVToColor(hsv))

                AlbumAdaptivePalette(primaryAdapted, secondaryAdapted)
            }.getOrNull() ?: AlbumAdaptivePalette(fallbackAccent, fallbackSecondary)

            cache.put(albumArtUri, extracted)
            extracted
        }
    }
}
