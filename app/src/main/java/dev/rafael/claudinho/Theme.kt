package dev.rafael.claudinho

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tons quentes, de papel. */
@Immutable
class Tones(
    val dark: Boolean, val paper: Color, val surface: Color, val soft: Color, val line: Color,
    val ink: Color, val dim: Color, val accent: Color, val onAccent: Color, val error: Color,
)

private val Day = Tones(false, Color(0xFFFAF9F5), Color(0xFFFFFFFF), Color(0xFFF0EEE6), Color(0xFFE2DFD3), Color(0xFF1F1E1B), Color(0xFF6B6962), Color(0xFFBD5B3D), Color.White, Color(0xFFB3372B))
private val Night = Tones(true, Color(0xFF262521), Color(0xFF31302C), Color(0xFF3B3A35), Color(0xFF494842), Color(0xFFF5F3EC), Color(0xFFB7B4A9), Color(0xFFDE8160), Color(0xFF2A1710), Color(0xFFF0938A))

val LocalTones = staticCompositionLocalOf { Day }
val Serif = FontFamily.Serif

@Composable
fun ClaudinhoTheme(content: @Composable () -> Unit) {
    val dark = when (Core.settings.theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val t = if (dark) Night else Day
    val base = if (dark) darkColorScheme() else lightColorScheme()
    MaterialTheme(base.copy(
        primary = t.accent, onPrimary = t.onAccent, background = t.paper, onBackground = t.ink, surface = t.paper, onSurface = t.ink,
        surfaceVariant = t.soft, onSurfaceVariant = t.dim, outline = t.line, outlineVariant = t.line, error = t.error,
        surfaceContainerHighest = t.soft, surfaceContainerHigh = t.surface, surfaceContainerLow = t.paper, secondaryContainer = t.soft, onSecondaryContainer = t.ink,
    )) {
        CompositionLocalProvider(LocalTones provides t, LocalContentColor provides t.ink, content = content)
    }
}

val Body15 = TextStyle(fontSize = 15.sp, lineHeight = 21.sp)
val Small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)

// ---- ícones de traço, 24x24 ----

object Icons {
    private fun icon(name: String, d: String, fill: Boolean = false) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes(d), fill = if (fill) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

    val Menu = icon("menu", "M4,8h16M4,16h10")
    val New = icon("new", "M12,5v14M5,12h14")
    val Back = icon("back", "M19,12H5M11,18l-6,-6l6,-6")
    val Up = icon("up", "M12,19V5M6,11l6,-6l6,6")
    val Stop = icon("stop", "M8,8h8v8h-8z", fill = true)
    val Mic = icon("mic", "M12,3a3,3 0 0 1 3,3v5a3,3 0 0 1 -6,0V6a3,3 0 0 1 3,-3zM5.5,11a6.5,6.5 0 0 0 13,0M12,17.5V21")
    val Close = icon("close", "M6,6l12,12M18,6L6,18")
    val Check = icon("check", "M5,12.5l4.5,4.5L19,7.5")
    val Eye = icon("eye", "M2.5,12C5,7.5 8.3,5.5 12,5.5S19,7.5 21.5,12C19,16.5 15.7,18.5 12,18.5S5,16.5 2.5,12zM12,9a3,3 0 1 0 0,6a3,3 0 1 0 0,-6")
    val Hand = icon("hand", "M9,11V5.5a1.5,1.5 0 0 1 3,0V11M12,10V4.5a1.5,1.5 0 0 1 3,0V11M15,11V6.5a1.5,1.5 0 0 1 3,0V14a7,7 0 0 1 -7,7c-3,0 -4.5,-1.5 -6,-4.5L4.2,13.4a1.5,1.5 0 0 1 2.6,-1.5L9,14.5V8")
    val Face = icon("face", "M12,3.5a8.5,8.5 0 1 0 0,17a8.5,8.5 0 1 0 0,-17M9,9.5v1.5M15,9.5v1.5M8.5,14.5c2,2 5,2 7,0")
    val Bookmark = icon("bookmark", "M7,4h10a1,1 0 0 1 1,1v15l-6,-4l-6,4V5a1,1 0 0 1 1,-1z")
    val Link = icon("link", "M10,14a4,4 0 0 0 6,0.4l3,-3a4,4 0 0 0 -5.7,-5.7L12,7M14,10a4,4 0 0 0 -6,-0.4l-3,3a4,4 0 0 0 5.7,5.7L12,17")
    val Trash = icon("trash", "M4,7h16M9,7V4h6v3M6,7l1,13h10l1,-13M10,11v5M14,11v5")
    val Search = icon("search", "M11,4a7,7 0 1 0 0,14a7,7 0 1 0 0,-14M20.5,20.5L16,16")
    val Expand = icon("expand", "M14,4h6v6M20,4l-7,7M10,20H4v-6M4,20l7,-7")
    val Copy = icon("copy", "M9,9h10v11H9zM15,9V4H5v11h4")
    val Hide = icon("hide", "M6,9l6,6l6,-6")
}

@Composable
fun Glyph(icon: ImageVector, size: Dp = 22.dp, tint: Color = LocalContentColor.current) = Icon(icon, null, Modifier.size(size), tint)

// ---- peças ----

/** Encolhe um pouco ao toque, com mola. */
@Composable
fun Modifier.press(onClick: () -> Unit, enabled: Boolean = true, label: String? = null): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val k by animateFloatAsState(if (down) 0.95f else 1f, spring(0.5f, 700f), label = "press")
    return graphicsLayer { scaleX = k; scaleY = k }.clickable(source, null, enabled, label, Role.Button, onClick)
}

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, fill: Color = Color.Transparent, tint: Color = LocalTones.current.ink, enabled: Boolean = true, size: Dp = 44.dp) {
    Box(modifier.size(48.dp).press(onClick, enabled, label), Alignment.Center) {
        Box(Modifier.size(size).background(fill, CircleShape), Alignment.Center) {
            Icon(icon, label, Modifier.size(22.dp), tint)
        }
    }
}

@Composable
fun Chip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean = false, icon: ImageVector? = null) {
    val t = LocalTones.current
    val fill by animateColorAsState(if (on) t.accent else t.soft, label = "chip")
    val ink by animateColorAsState(if (on) t.onAccent else t.ink, label = "chipInk")
    Row(
        modifier.heightIn(min = 40.dp).press(onClick).semantics { selected = on }.background(fill, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        icon?.let { Glyph(it, 18.dp, ink) }
        Text(text, style = Small.copy(fontWeight = FontWeight.Medium), color = ink)
    }
}

@Composable
fun Group(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTones.current
    Column(Modifier.fillMaxWidth()) {
        title?.let { Text(it, style = Small.copy(fontWeight = FontWeight.Medium), color = t.dim, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)) }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(t.surface).padding(16.dp), Arrangement.spacedBy(16.dp), content = content)
    }
}

@Composable
fun Toggle(title: String, detail: String?, on: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    val t = LocalTones.current
    Row(
        Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null, role = Role.Switch) { onChange(!on) }.semantics { role = Role.Switch },
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        icon?.let { Glyph(it) }
        Column(Modifier.weight(1f)) {
            Text(title, style = Body15.copy(fontWeight = FontWeight.Medium))
            detail?.let { Text(it, style = Small, color = t.dim) }
        }
        Switch(on, onChange, colors = SwitchDefaults.colors(uncheckedThumbColor = t.dim, uncheckedBorderColor = t.dim, uncheckedTrackColor = t.soft))
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, main: Boolean = true) {
    val t = LocalTones.current
    Box(
        modifier.heightIn(min = 48.dp).press(onClick).background(if (main) t.accent else t.soft, RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 13.dp),
        Alignment.Center,
    ) { Text(text, style = Body15.copy(fontWeight = FontWeight.Medium), color = if (main) t.onAccent else t.ink) }
}
