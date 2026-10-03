package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** The one button style for the whole app: square corners, ALL-CAPS label.
 * Variants only differ in background/foreground. */
enum class TacticalVariant(val bg: Color, val fg: Color) {
    Primary(WardenColors.primary, Color.White),
    Dark(WardenColors.ink, Color.White),
    Green(WardenColors.secondary, Color.White),
    Outline(Color.Transparent, WardenColors.primary),
}

@Composable
fun TacticalButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TacticalVariant = TacticalVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val active = enabled && !loading
    val outline = if (variant == TacticalVariant.Outline) {
        Modifier.border(1.5.dp, WardenColors.primary)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .alpha(
                when {
                    !active -> 0.45f
                    pressed -> 0.85f
                    else -> 1f
                },
            )
            .background(variant.bg)
            .then(outline)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = variant.fg,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Text(
                text = title.uppercase(),
                color = variant.fg,
                fontSize = 13.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
