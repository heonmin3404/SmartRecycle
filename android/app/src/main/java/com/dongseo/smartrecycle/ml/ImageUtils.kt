package com.dongseo.smartrecycle.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

object ImageUtils {

    /** Uri → Bitmap. ImageDecoder가 EXIF 회전을 자동 반영한다. 긴 변을 maxSide로 축소. */
    fun load(context: Context, uri: Uri, maxSide: Int = 1024): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // getPixels()를 쓰기 위해 필요
            val w = info.size.width
            val h = info.size.height
            val longest = max(w, h)
            if (longest > maxSide) {
                val scale = maxSide.toFloat() / longest
                decoder.setTargetSize((w * scale).toInt(), (h * scale).toInt())
            }
        }.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun toJpeg(bitmap: Bitmap, quality: Int = 85): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }

    /** 카메라 촬영용 임시 파일 Uri (res/xml/file_paths.xml의 cache-path) */
    fun newCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, "images").apply { mkdirs() }
        val file = File.createTempFile("shot_", ".jpg", dir)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
