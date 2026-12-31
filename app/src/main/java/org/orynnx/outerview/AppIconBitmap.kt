package org.orynnx.outerview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import kotlin.math.abs

internal fun decodeAppIcon(decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(options)
    if (options.outWidth !in 1..8192 || options.outHeight !in 1..8192) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 512) options.inSampleSize *= 2
    val image = decode(options) ?: return null
    val side = minOf(image.width, image.height)
    if (image.width == image.height) return image

    // 横图比较中、左、右三个方框，竖图比较中、上、下。优先保留细节集中的区域。
    val space = abs(image.width - image.height)
    val stride = maxOf(side / 32, 1)
    fun brightness(x: Int, y: Int): Int {
        val rgb = image.getPixel(x, y)
        return Color.red(rgb) + 2 * Color.green(rgb) + Color.blue(rgb)
    }
    val (left, top) = listOf(space / 2, 0, space).map {
        if (image.width > side) it to 0 else 0 to it
    }.maxBy { (left, top) ->
        var score = 0
        for (y in top + stride until top + side step stride) {
            for (x in left + stride until left + side step stride) {
                val value = brightness(x, y)
                score += abs(value - brightness(x - stride, y)) + abs(value - brightness(x, y - stride))
            }
        }
        score
    }
    return Bitmap.createBitmap(image, left, top, side, side)
}

internal fun previewIcon(bytes: ByteArray): ByteArray {
    val image = decodeAppIcon { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
        ?: error("无法读取应用预览图")
    val icon = Bitmap.createScaledBitmap(image, 192, 192, true)
    val output = ByteArrayOutputStream()
    check(icon.compress(Bitmap.CompressFormat.PNG, 100, output))
    return output.toByteArray()
}
