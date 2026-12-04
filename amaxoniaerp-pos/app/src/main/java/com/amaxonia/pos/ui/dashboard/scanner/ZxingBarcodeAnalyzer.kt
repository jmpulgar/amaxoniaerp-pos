package com.amaxonia.pos.ui.dashboard.scanner

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Decodifica códigos de barra/QR desde el plano Y de CameraX con ZXing (sin Google Play
 * Services, para que funcione igual en Sunmi/iMin). Rota el cuadro según la orientación del
 * sensor para que un código horizontal en pantalla también sea horizontal para el lector 1D,
 * y solo analiza la franja central que coincide con el marco visible.
 */
class ZxingBarcodeAnalyzer(
    private val onDetected: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    /** Mientras esté en `true` se descartan cuadros (resolviendo o mostrando feedback). */
    val paused = AtomicBoolean(false)

    private val reader =
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to SUPPORTED_FORMATS,
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
    private var rotatedBuffer = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        image.use { frame ->
            if (paused.get()) return
            val source = frame.toLuminanceSource() ?: return
            decode(source)?.let { text ->
                paused.set(true)
                onDetected(text)
            }
        }
    }

    private fun decode(source: LuminanceSource): String? {
        val bitmaps =
            listOf(
                BinaryBitmap(HybridBinarizer(source)),
                BinaryBitmap(GlobalHistogramBinarizer(source)),
            )
        for (bitmap in bitmaps) {
            try {
                return reader.decodeWithState(bitmap).text?.trim()?.takeIf { it.isNotEmpty() }
            } catch (_: NotFoundException) {
                // Sin código en este cuadro: se intenta con el siguiente binarizador.
            } catch (_: ReaderException) {
                // Código parcial o ilegible: se descarta el cuadro.
            } finally {
                reader.reset()
            }
        }
        return null
    }

    private fun ImageProxy.toLuminanceSource(): LuminanceSource? {
        val plane = planes.firstOrNull() ?: return null
        val buffer = plane.buffer.duplicate().apply { rewind() }
        val rowStride = plane.rowStride
        val srcWidth = width
        val srcHeight = height
        val rotation = imageInfo.rotationDegrees
        val rotated = rotation == ROTATION_90 || rotation == ROTATION_270
        val outWidth = if (rotated) srcHeight else srcWidth
        val outHeight = if (rotated) srcWidth else srcHeight
        if (rotatedBuffer.size != outWidth * outHeight) rotatedBuffer = ByteArray(outWidth * outHeight)
        val out = rotatedBuffer
        val row = ByteArray(rowStride)
        for (y in 0 until srcHeight) {
            buffer.position(y * rowStride)
            buffer.get(row, 0, minOf(rowStride, buffer.remaining()))
            for (x in 0 until srcWidth) {
                val index =
                    when (rotation) {
                        ROTATION_90 -> x * outWidth + (outWidth - 1 - y)
                        ROTATION_180 -> (outHeight - 1 - y) * outWidth + (outWidth - 1 - x)
                        ROTATION_270 -> (outHeight - 1 - x) * outWidth + y
                        else -> y * outWidth + x
                    }
                out[index] = row[x]
            }
        }
        val cropWidth = (outWidth * CROP_WIDTH_FRACTION).toInt()
        val cropHeight = (outHeight * CROP_HEIGHT_FRACTION).toInt()
        return PlanarYUVLuminanceSource(
            out,
            outWidth,
            outHeight,
            (outWidth - cropWidth) / 2,
            (outHeight - cropHeight) / 2,
            cropWidth,
            cropHeight,
            false,
        )
    }

    private companion object {
        const val ROTATION_90 = 90
        const val ROTATION_180 = 180
        const val ROTATION_270 = 270
        const val CROP_WIDTH_FRACTION = 0.9f
        const val CROP_HEIGHT_FRACTION = 0.5f

        val SUPPORTED_FORMATS =
            listOf(
                BarcodeFormat.EAN_13,
                BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_128,
                BarcodeFormat.CODE_39,
                BarcodeFormat.CODE_93,
                BarcodeFormat.ITF,
                BarcodeFormat.CODABAR,
                BarcodeFormat.QR_CODE,
                BarcodeFormat.DATA_MATRIX,
            )
    }
}
