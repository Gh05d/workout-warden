package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.workoutwarden.ui.theme.WardenColors

/** Paper card with a 1 dp rule border — the Tactical Logbook card. */
@Composable
fun WardenCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    gap: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

/** ALL-CAPS card label (fontSize 11, letterSpacing 1.4, faint). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = WardenColors.faint) {
    Text(text = text.uppercase(), color = color, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, modifier = modifier)
}

/** Plan tag pill — same shape on Home, Weeks and the plan switcher. */
@Composable
fun Pill(text: String, bg: Color, fg: Color, fontSize: Int = 10) {
    Box(Modifier.background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text = text.uppercase(), color = fg, fontSize = fontSize.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}

/** warnBg banner with a 4 dp warn left rule (Home/Weeks load errors). The two text
 * colours are the RN banner's own (#bf360c, #5d4037) — banner-local, as in RN. */
@Composable
fun ErrorBanner(title: String?, body: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.warnBg)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.warn))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, color = Color(0xFFBF360C), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(body, color = Color(0xFF5D4037), fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

/** Modal spinner while a long DB operation runs (RN LoadingModal). */
@Composable
fun LoadingOverlay(visible: Boolean) {
    if (!visible) return
    Dialog(onDismissRequest = {}) {
        Box(Modifier.background(WardenColors.paper).padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = WardenColors.primary)
        }
    }
}

@Composable
fun FullScreenLoading() {
    Box(Modifier.fillMaxSize().background(WardenColors.cream), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = WardenColors.primary)
    }
}
