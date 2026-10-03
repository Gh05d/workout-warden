package com.workoutwarden.ui.home

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL

private const val PUPPY_TIMEOUT_MS = 5000

/** Card width the image is decoded for (Pixel 7: 1080 px screen). */
private const val PUPPY_TARGET_WIDTH = 1080

/** Once per app run, like RN (its Home tab stayed mounted): the quote doesn't change and
 * the image isn't re-fetched on every return to Home. A failed fetch retries next time. */
private object VibeMemory {
    val quote: String = DEMOTIVATIONAL_QUOTES.random()
    var puppy: ImageBitmap? = null
}

/** Purely decorative: fetched here, where it renders (never on the startup path);
 * offline/slow/failing = the flat card. */
private fun fetchPuppy(): ImageBitmap? = runCatching {
    fun get(url: String): ByteArray = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = PUPPY_TIMEOUT_MS
        readTimeout = PUPPY_TIMEOUT_MS
        try {
            inputStream.use { it.readBytes() }
        } finally {
            disconnect()
        }
    }
    val url = parsePuppyUrl(String(get("https://dog.ceo/api/breeds/image/random"))) ?: return null
    val bytes = get(url)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val opts = BitmapFactory.Options().apply { inSampleSize = puppySampleSize(bounds.outWidth, PUPPY_TARGET_WIDTH) }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
}.getOrNull()

/** readTimeout bounds each read, not the whole download — a drip-feeding server could take
 * far longer. The card stops waiting after 5 s in total; the abandoned fetch just ends. */
@OptIn(DelicateCoroutinesApi::class)
private suspend fun fetchPuppyWithin5s(): ImageBitmap? {
    val fetch = GlobalScope.async(Dispatchers.IO) { fetchPuppy() }
    return withTimeoutOrNull(PUPPY_TIMEOUT_MS.toLong()) { fetch.await() }
}

@Composable
fun VibeCard() {
    val quote = VibeMemory.quote
    var puppy by remember { mutableStateOf(VibeMemory.puppy) }
    LaunchedEffect(Unit) {
        if (puppy == null) {
            puppy = fetchPuppyWithin5s()
            VibeMemory.puppy = puppy
        }
    }
    Box(Modifier.fillMaxWidth().height(220.dp).background(WardenColors.ink), contentAlignment = Alignment.BottomStart) {
        puppy?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("TODAY'S VIBE", color = Color(0xFFFFB060), fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            Text("“$quote”", color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, fontStyle = FontStyle.Italic)
        }
    }
}
