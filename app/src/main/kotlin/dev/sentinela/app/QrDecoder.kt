package dev.sentinela.app

import android.graphics.Bitmap
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

object QrDecoder {
    private val HINTS = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))

    fun decode(source: LuminanceSource): String? = read(source) ?: read(source.invert())

    fun decode(bitmap: Bitmap): String? {
        val px = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return decode(RGBLuminanceSource(bitmap.width, bitmap.height, px))
    }

    private fun read(s: LuminanceSource): String? = try { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(s)), HINTS).text } catch (_: ReaderException) { null }
}

class QrFrameAnalyzer(private val onFound: (String) -> Unit) : ImageAnalysis.Analyzer {
    override fun analyze(image: ImageProxy) = image.use {
        val plane = it.planes[0]
        val data = ByteArray(plane.buffer.remaining()).also(plane.buffer::get)
        // A última linha pode vir sem o preenchimento do stride.
        val full = if (data.size >= plane.rowStride * it.height) data else data.copyOf(plane.rowStride * it.height)
        QrDecoder.decode(PlanarYUVLuminanceSource(full, plane.rowStride, it.height, 0, 0, it.width, it.height, false))?.let(onFound)
        Unit
    }
}
