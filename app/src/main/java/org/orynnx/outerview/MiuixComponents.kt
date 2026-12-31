package org.orynnx.outerview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun <T : Any> rememberAppIcon(source: T?, decode: (T, BitmapFactory.Options) -> Bitmap?): ImageBitmap? {
    if (source == null) return null
    return produceState<ImageBitmap?>(null, source) {
        value = withContext(Dispatchers.IO) {
            decodeAppIcon { decode(source, it) }?.asImageBitmap()
        }
    }.value
}

@Composable
internal fun AppIcon(name: String, path: String?) {
    val icon = rememberAppIcon(path, BitmapFactory::decodeFile)
    Surface(
        modifier = Modifier.size(48.dp),
        shape = RoundedCornerShape(15.dp),
        color = MiuixTheme.colorScheme.secondaryContainer,
        contentColor = MiuixTheme.colorScheme.onSecondaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (icon != null) {
                Image(icon, null, Modifier.size(48.dp))
            } else {
                Text(
                    text = name.trim().let { if (it.isEmpty()) "应" else String(Character.toChars(it.codePointAt(0))) },
                    style = MiuixTheme.textStyles.title2,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
