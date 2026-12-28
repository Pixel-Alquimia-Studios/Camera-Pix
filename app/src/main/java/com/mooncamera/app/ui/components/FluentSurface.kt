package com.mooncamera.app.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mooncamera.app.ui.theme.LocalFluentColors

/**
 * Fires a subtle clock-tick haptic ideal for dials, carousels, and step controls.
 */
fun performTickHaptic(view: View) {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.CLOCK_TICK
    } else {
        HapticFeedbackConstants.VIRTUAL_KEY
    }
    view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
}

/**
 * Fires a light confirmation haptic for buttons and toggles.
 */
fun performLightHaptic(view: View) {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        HapticFeedbackConstants.KEYBOARD_PRESS
    } else {
        HapticFeedbackConstants.VIRTUAL_KEY
    }
    view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
}

/**
 * Applies a Fluent Design acrylic border and translucent vertical glass gradient.
 */
fun Modifier.fluentAcrylic(
    shape: Shape = RoundedCornerShape(20.dp),
    topColor: Color,
    bottomColor: Color,
    borderColor: Color,
    borderWidth: Dp = 0.8.dp
): Modifier = this
    .clip(shape)
    .background(
        brush = Brush.verticalGradient(colors = listOf(topColor, bottomColor)),
        shape = shape
    )
    .border(width = borderWidth, color = borderColor, shape = shape)

/**
 * Floating Fluent Design acrylic container.
 * On Android 12+ (API 31+), applies a soft blur only to an internal sheen layer
 * so foreground text and icons remain crisp.
 */
@Composable
fun FluentGlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    highOpacity: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val fluent = LocalFluentColors.current
    val topColor = if (highOpacity) fluent.panelTopStrong else fluent.panelTop
    val bottomColor = if (highOpacity) fluent.panelBottomStrong else fluent.panelBottom

    Box(
        modifier = modifier
            .fluentAcrylic(
                shape = shape,
                topColor = topColor,
                bottomColor = bottomColor,
                borderColor = fluent.borderSubtle,
                borderWidth = 0.8.dp
            )
    ) {
        // Subtle frosted specular highlight layer (blurred only on API 31+ without blurring content)
        val sheenModifier = Modifier
            .matchParentSize()
            .then(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(radius = 18.dp)
                } else {
                    Modifier
                }
            )
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        fluent.specularSheen,
                        Color.Transparent,
                        Color.Transparent
                    )
                )
            )
        Box(modifier = sheenModifier)
        content()
    }
}

/**
 * Fluent Design interactive pill toggle chip with smooth color/scale animation and haptic click.
 */
@Composable
fun FluentChip(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val view = LocalView.current
    val fluent = LocalFluentColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "chipScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else fluent.chipInactive,
        animationSpec = tween(durationMillis = 160),
        label = "chipBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.9f) else fluent.borderSubtle,
        animationSpec = tween(durationMillis = 160),
        label = "chipBorder"
    )
    val fgColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimary else fluent.contentPrimary,
        animationSpec = tween(durationMillis = 160),
        label = "chipFg"
    )

    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(shape)
            .background(bgColor)
            .border(0.8.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    performLightHaptic(view)
                    onClick()
                }
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = fgColor,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = text,
            color = fgColor,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
