package com.cybrdelic.antigravity.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Canonical capsule segmented control shared across all pickers, tabs, and settings. */
@Composable
fun <T> CybrSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalCybrPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CybrShapes.Capsule)
            .background(p.surfaceAlt)
            .border(0.75.dp, p.hairline, CybrShapes.Capsule)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val bg by animateColorAsState(if (active) p.surface else Color.Transparent, label = "segBg")
            val fg by animateColorAsState(if (active) p.ink else p.muted, label = "segFg")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CybrShapes.Capsule)
                    .background(bg)
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Canonical capsule chip: neutral hairline when unselected, accented ONLY when selected. */
@Composable
fun CybrChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color? = null,
    selectedBg: Color? = null,
    leadingDotColor: Color? = null,
    mono: Boolean = false,
) {
    val p = LocalCybrPalette.current
    val fg = if (selected) (selectedColor ?: p.accentText) else p.muted
    val bg = if (selected) (selectedBg ?: p.accentSubtle) else p.surface
    val stroke = if (selected) (selectedColor ?: p.accent).copy(alpha = 0.45f) else p.hairline

    Row(
        modifier = modifier
            .clip(CybrShapes.Capsule)
            .background(bg)
            .border(0.75.dp, stroke, CybrShapes.Capsule)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingDotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CybrShapes.Capsule)
                    .background(leadingDotColor),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CybrPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val p = LocalCybrPalette.current
    Box(
        modifier = modifier
            .clip(CybrShapes.Capsule)
            .background(if (enabled) p.accent else p.accent.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = p.onAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun CybrSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val p = LocalCybrPalette.current
    Box(
        modifier = modifier
            .clip(CybrShapes.Capsule)
            .background(p.surfaceAlt)
            .border(0.75.dp, p.hairline, CybrShapes.Capsule)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = if (enabled) p.ink else p.faint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun CybrDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val p = LocalCybrPalette.current
    Box(
        modifier = modifier
            .clip(CybrShapes.Capsule)
            .background(if (enabled) p.red else p.red.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Calm architectural surface card (14dp radius + 0.75dp hairline). */
@Composable
fun CybrSurfaceCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(13.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalCybrPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .cybrSurface(p.surface, borderColor ?: p.hairline, CybrShapes.Surface)
            .padding(contentPadding),
        content = content,
    )
}

/** Canonical code/diff/log/terminal container (14dp radius + surfaceAlt fill + hairline). */
@Composable
fun CybrCodeWell(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalCybrPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Surface)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun CybrTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    mono: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalCybrPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CybrShapes.Surface)
            .background(p.surfaceAlt)
            .border(0.75.dp, p.hairline, CybrShapes.Surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = p.faint,
                    fontSize = 13.sp,
                    fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                textStyle = TextStyle(
                    color = p.ink,
                    fontSize = 13.sp,
                    fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                    lineHeight = 19.sp,
                ),
                cursorBrush = SolidColor(p.accent),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

@Composable
fun CybrSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalCybrPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = p.faint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun CybrActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconName: String? = null,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingColor: Color? = null,
    titleColor: Color? = null,
) {
    val p = LocalCybrPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CybrShapes.Micro)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!iconName.isNullOrEmpty()) {
            CybrIcon(name = iconName, tint = titleColor ?: p.muted, size = 16.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = titleColor ?: p.ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = p.muted,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingText,
                color = trailingColor ?: p.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun CybrSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val p = LocalCybrPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CybrShapes.Micro)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = p.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, color = p.faint, fontSize = 11.5.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.onAccent,
                checkedTrackColor = p.accent,
                uncheckedThumbColor = p.muted,
                uncheckedTrackColor = p.surfaceAlt,
                uncheckedBorderColor = p.hairline,
            ),
        )
    }
}

@Composable
fun CybrDiagRow(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalCybrPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = p.faint,
            fontSize = 12.sp,
            modifier = Modifier.width(126.dp),
        )
        Text(
            text = value,
            color = p.muted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Calm steady 6dp status indicator (no pulsing neon halo). */
@Composable
fun CybrStatusDot(color: Color, size: Dp = 6.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CybrShapes.Capsule)
            .background(color),
    )
}

@Composable
fun CybrContextMeterBar(percent: Double, modifier: Modifier = Modifier) {
    val p = LocalCybrPalette.current
    val frac = (percent / 100.0).coerceIn(0.0, 1.0).toFloat()
    val fill = when {
        percent >= 90.0 -> p.red
        percent >= 75.0 -> p.amber
        else -> p.accent
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(CybrShapes.Capsule)
            .background(p.ink.copy(alpha = 0.12f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(frac)
                .height(3.dp)
                .clip(CybrShapes.Capsule)
                .background(fill),
        )
    }
}

@Composable
fun CybrHairline(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier, thickness = 0.75.dp, color = LocalCybrPalette.current.hairline)
}

/** Subtle status-bar-only top scrim preventing scrolled text from colliding with clock/icons. */
@Composable
fun CybrStatusBarScrim(height: Dp, modifier: Modifier = Modifier) {
    val p = LocalCybrPalette.current
    val topCol = if (p.transparentGlass) Color.Transparent else p.bg.copy(alpha = 0.92f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(Brush.verticalGradient(listOf(topCol, Color.Transparent))),
    )
}

@Composable
fun CybrEmptyState(
    iconName: String,
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
) {
    val p = LocalCybrPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CybrIcon(name = iconName, tint = p.faint, size = 24.dp)
        Spacer(Modifier.height(10.dp))
        Text(text = title, color = p.muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(text = subtitle, color = p.faint, fontSize = 12.sp)
        }
    }
}

@Composable
fun CybrErrorCard(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val p = LocalCybrPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .cybrSurface(p.redBg, p.red.copy(alpha = 0.40f), CybrShapes.Surface)
            .padding(12.dp),
    ) {
        Text(text = message, color = p.red, fontSize = 12.5.sp)
        if (onRetry != null) {
            Spacer(Modifier.height(8.dp))
            CybrSecondaryButton(text = "Retry", onClick = onRetry)
        }
    }
}

/** Clean, unified modal sheet container (uniform 24dp radius, zero 22dp elevation / rainbow fringe). */
@Composable
fun CybrSheetScaffold(
    title: String,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalCybrPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CybrShapes.SheetTop)
            .background(p.sheetBg)
            .border(0.75.dp, p.hairline, CybrShapes.SheetTop)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(width = 36.dp, height = 4.dp)
                .clip(CybrShapes.Capsule)
                .background(p.ink.copy(alpha = 0.18f)),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                CybrIconButton(iconName = "chevron_left", contentDescription = "Back", onClick = onBack)
            }
            Text(
                text = title,
                color = p.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = trailing,
                )
            }
            CybrIconButton(iconName = "close", contentDescription = "Close", onClick = onDismiss)
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
fun CybrIconButton(
    iconName: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    iconSize: Dp = 18.dp,
    touchSize: Dp = 40.dp,
) {
    val p = LocalCybrPalette.current
    Box(
        modifier = modifier
            .size(touchSize)
            .clip(CybrShapes.Capsule)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CybrIcon(name = iconName, tint = tint ?: p.muted, size = iconSize, contentDescription = contentDescription)
    }
}
