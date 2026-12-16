package dev.nexcut.studio.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nexcut.studio.*
import dev.nexcut.studio.ui.theme.*

@Composable
internal fun LayersList(edit: Edit, hidden: Set<Glyph>, toggle: (Glyph) -> Unit, open: (Glyph) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { expanded = !expanded }
            .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val count = 1 + (if (edit.title.isNotBlank()) 1 else 0) + (if (edit.audio != null) 1 else 0)
            Text("Layers", fontWeight = FontWeight.Medium)
            Text("  $count · show or hide in preview", Modifier.weight(1f), color = Muted, fontSize = 13.sp)
            Mark(if (expanded) Glyph.Up else Glyph.Down, 18)
        }
        if (expanded) {
            Layer("Video", Primary, Glyph.Video, edit.length, hidden, toggle) { open(Glyph.Edit) }
            if (edit.title.isNotBlank()) Layer("Text", Lavender, Glyph.Text, edit.length, hidden, toggle) { open(Glyph.Text) }
            if (edit.audio != null) Layer("Music", Cyan, Glyph.Audio, edit.length, hidden, toggle) { open(Glyph.Audio) }
        }
    }
}

@Composable
private fun Layer(label: String, color: Color, icon: Glyph, length: Long,
                  hidden: Set<Glyph>, toggle: (Glyph) -> Unit, open: () -> Unit) {
    val off = icon in hidden
    val shape = RoundedCornerShape(6.dp)
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(shape)
        .background(SurfaceColor).border(1.dp, Outline, shape).padding(start = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 44.dp).clickable(onClick = open).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(when(icon) {
                Glyph.Video -> Action
                Glyph.Audio -> Color(0xFF0B6E99)
                else -> Color(0xFFAA89DC)
            }, RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) { Mark(icon, 21, Color.White) }
            Spacer(Modifier.width(12.dp))
            Text(label, Modifier.widthIn(min = 55.dp), color = if (off) Muted else Ink, fontWeight = FontWeight.Medium)
            Box(Modifier.padding(horizontal = 8.dp).size(8.dp).background(color, RoundedCornerShape(50)))
            Text("0:00 – ${clockTime(length)}", color = Muted, fontSize = 13.sp)
        }
        ActionIcon(if (off) Glyph.Hidden else Glyph.Eye,
            (if (off) "Show " else "Hide ") + label + " in preview") { toggle(icon) }
    }
}
