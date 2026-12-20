package uk.co.bedroomcodestudios.lodestar.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.max

/** Pin photos live in filesDir/photos as small JPEGs, so they stay on the phone. */
object Photos {
    private const val MAX_SIDE = 1600

    fun dir(ctx: Context): File = File(ctx.filesDir, "photos").apply { mkdirs() }

    fun file(ctx: Context, name: String): File = File(dir(ctx), name)

    /** A temporary file the camera app writes into, shared through our FileProvider. */
    fun cameraTarget(ctx: Context): Uri {
        val f = File(ctx.cacheDir, "camera/shot.jpg")
        f.parentFile?.mkdirs()
        if (f.exists()) f.delete()
        f.createNewFile()
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    /**
     * Copies a picture (camera shot or gallery pick) into the app as a resized JPEG
     * with the right way up. Returns the new file name, or null if it couldn't be read.
     */
    fun save(ctx: Context, src: Uri, pinId: String): String? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) null else {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = ctx.contentResolver.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            val rotation = try {
                ctx.contentResolver.openInputStream(src)?.use {
                    when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }
            val scale = MAX_SIDE.toFloat() / max(bmp.width, bmp.height)
            if (rotation != 0f || scale < 1f) {
                val m = Matrix()
                if (scale < 1f) m.postScale(scale, scale)
                if (rotation != 0f) m.postRotate(rotation)
                val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (out != bmp) bmp.recycle()
                bmp = out
            }
            val name = "$pinId-${System.currentTimeMillis()}.jpg"
            file(ctx, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bmp.recycle()
            name
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun delete(ctx: Context, name: String) {
        if (name.isNotBlank()) file(ctx, name).delete()
    }

    /** Loads a photo scaled down to roughly [side] pixels on its longer edge. */
    fun load(ctx: Context, name: String, side: Int): Bitmap? = try {
        val f = file(ctx, name)
        if (name.isBlank() || !f.exists()) null else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}
