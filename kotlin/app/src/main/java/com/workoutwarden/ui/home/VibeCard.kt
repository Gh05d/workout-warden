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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private const val PUPPY_TIMEOUT_MS = 5000

/** Purely decorative: fetched here, where it renders (never on the startup path), bounded
 * by a 5 s connect + read timeout; offline/slow/failing = the flat card. */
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
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()

@Composable
fun VibeCard() {
    val quote = remember { DEMOTIVATIONAL_QUOTES.random() }
    var puppy by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) { puppy = withContext(Dispatchers.IO) { fetchPuppy() } }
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
