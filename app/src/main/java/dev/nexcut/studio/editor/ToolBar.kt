package dev.nexcut.studio.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.ui.theme.*

// Paths share a 24-unit grid and are independent of platform emoji fonts.
enum class Glyph(val path: String, val solid: Boolean = false) {
    Back("M20 12H4 M11 5L4 12L11 19"),
    Undo("M9 5L4 10L9 15 M4 10H15C23 10 23 20 15 20H10"),
    Full("M4 9V4H9 M15 4H20V9 M20 15V20H15 M9 20H4V15 M4 4L10 10 M20 4L14 10 M4 20L10 14 M20 20L14 14"),
    Play("M5 2L21 12L5 22Z", true),
    Pause("M5 3H10V21H5Z M14 3H19V21H14Z", true),
    Prev("M3 3H6V21H3Z M20 3L6 12L20 21Z", true),
    Next("M18 3H21V21H18Z M4 3L18 12L4 21Z", true),
    Video("M2 5H16V19H2Z M16 10L22 6V18L16 14Z M7 8V16L13 12Z", true),
    Eye("M2 12Q12 -2 22 12Q12 26 2 12Z M15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12"),
    Hidden("M2 12Q12 -2 22 12Q12 26 2 12Z M3 3L21 21"),
    Edit("M4 3L19 18 M20 3L5 18 M9 18A3 3 0 1 1 3 18A3 3 0 1 1 9 18 M21 18A3 3 0 1 1 15 18A3 3 0 1 1 21 18"),
    Text("M5 7V4H19V7 M12 5V20 M9 20H15"),
    Audio("M9 17V6L20 3V15 M9 9L20 6 M9 17A3 2.5 0 1 1 3 17A3 2.5 0 1 1 9 17 M20 15A3 2.5 0 1 1 14 15A3 2.5 0 1 1 20 15"),
    Captions("M4 4H20Q22 4 22 6V18Q22 20 20 20H4Q2 20 2 18V6Q2 4 4 4Z M10 10C5 6 4 18 10 14 M18 10C13 6 12 18 18 14"),
    Speed("M3 18A10 10 0 1 1 21 18 M12 15L18 7 M6 13L5 12 M9 9L8 7 M13 8V6"),
    Ratio("M3 3H21V21H3Z M3 8V3H8 M6 18L18 6 M12 6H18V12"),
    Up("M6 15L12 9L18 15"),
    Down("M6 9L12 15L18 9"),
    Plus("M5 12H19 M12 5V19"),
    Minus("M5 12H19"),
    Check("M4 12L9 17L20 6"),
    More("M4 10.5H7V13.5H4Z M10.5 10.5H13.5V13.5H10.5Z M17 10.5H20V13.5H17Z", true),
    Close("M6 6L18 18 M18 6L6 18"),
    Star("M12 3L14.6 8.9L21 9.5L16.2 13.7L17.6 20L12 16.7L6.4 20L7.8 13.7L3 9.5L9.4 8.9Z"),
    Redo("M15 5L20 10L15 15 M20 10H9C1 10 1 20 9 20H14"),
    Split("M12 2V22 M9 6H3V18H9 M15 6H21V18H15"),
    Adjust("M4 7H12 M18 7H20 M4 17H6 M12 17H20 M18 7A3 3 0 1 1 12 7A3 3 0 1 1 18 7 M12 17A3 3 0 1 1 6 17A3 3 0 1 1 12 17"),
    Copy("M9 9H20V20H9Z M15 9V4H4V15H9"),
    Earlier("M13 6L7 12L13 18 M19 6V18"),
    Later("M11 6L17 12L11 18 M5 6V18"),
    Guides("M3 3H21V21H3Z M9 3V21 M15 3V21 M3 9H21 M3 15H21"),
    Delete("M4 7H20 M9 7V4H15V7 M6 7L7 20H17L18 7 M10 11V16 M14 11V16"),
    Mask("M4 4H20V20H4Z M12 8A4 4 0 1 0 12 16A4 4 0 1 0 12 8"),
    Keyframe("M12 3L20 12L12 21L4 12Z"),
    Layers("M12 3L3 8L12 13L21 8Z M3 12.5L12 17.5L21 12.5 M3 17L12 22L21 17"),
    Snap("M6 4V13A6 6 0 0 0 18 13V4 M6 8H10 M14 8H18 M6 4H10V8 M14 4H18V8"),
    Transition("M4 6L11 12L4 18Z M20 6L13 12L20 18Z", true),
    Relink("M10 13A5 5 0 0 0 17.5 13L19.5 11A5 5 0 0 0 12.5 4L11 5.5 M14 11A5 5 0 0 0 6.5 11L4.5 13A5 5 0 0 0 11.5 20L13 18.5"),
    Search("M11 4A7 7 0 1 0 11 18A7 7 0 1 0 11 4 M16.5 16.5L21 21"),
    Warning("M12 3L22 20H2Z M12 9V14 M12 17V17.5")
}

@Composable
fun Mark(icon: Glyph, size: Int = 22, tint: Color = Color.Unspecified) {
    val resolvedTint = if (tint == Color.Unspecified) Ink else tint
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            if (icon.solid) drawPath(path, resolvedTint)
            else drawPath(path, resolvedTint, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The cut play mark, matching the launcher icon and adapting cleanly to Light & Dark One UI headers. */
@Composable
fun BrandMark(size: Int = 28) {
    val left = remember { PathParser().parsePathString(MARK_LEFT).toPath() }
    val right = remember { PathParser().parsePathString(MARK_RIGHT).toPath() }
    val leftTint = Ink
    val rightTint = Accent
    Canvas(Modifier.size(size.dp).semantics { contentDescription = "Cutvia" }) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(left, leftTint)
            drawPath(right, rightTint)
        }
    }
}

@Composable
fun ActionIcon(icon: Glyph, label: String, available: Boolean = true, width: Int = 44, action: () -> Unit) {
    Box(
        Modifier.size(width.dp, 44.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = available, role = Role.Button, onClick = action)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Mark(icon, tint = if (available) Ink else Muted.copy(alpha = .45f))
    }
}

@Composable
fun ToolBar(selectedTool: Glyph, onSelect: (Glyph) -> Unit) {
    val tools = listOf(
        Glyph.Edit,
        Glyph.Speed,
        Glyph.Mask,
        Glyph.Keyframe,
        Glyph.Layers,
        Glyph.Text,
        Glyph.Adjust,
        Glyph.Audio,
        Glyph.Ratio
    )
    HorizontalDivider(color = Outline)
    BoxWithConstraints(Modifier.fillMaxWidth().background(SurfaceColor)) {
        val minTabWidth = (60 * LocalDensity.current.fontScale).dp
        val width = maxOf(maxWidth / tools.size, minTabWidth)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tools.forEach { tool ->
                val active = selectedTool == tool
                val tint = if (active) Accent else Ink
                Column(
                    Modifier.width(width)
                        .padding(horizontal = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) NavyDeep else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelect(tool) }
                        .semantics { selected = active }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Mark(tool, 22, tint)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        toolLabel(tool),
                        color = if (active) Accent else Muted,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = if (width < 66.dp) 10.sp else 11.sp,
                        lineHeight = 14.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

internal fun toolLabel(tool: Glyph) = when (tool) {
    Glyph.Edit -> "Trim"
    Glyph.Ratio -> "Canvas"
    Glyph.Keyframe -> "Keyframes"
    else -> tool.name
}

@Composable
internal fun UpdateBanner(update: dev.nexcut.studio.account.Update, open: () -> Unit, dismiss: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(SurfaceColor)
            .border(1.dp, Accent.copy(alpha = .4f), RoundedCornerShape(16.dp))
            .padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Update available · ${update.version}",
            Modifier.weight(1f),
            fontSize = 13.sp,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        TextButton(open) { Text("View") }
        ActionIcon(Glyph.Close, "Dismiss update notice", action = dismiss)
    }
}
