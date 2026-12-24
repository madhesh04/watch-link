package com.madhesh.watchlink.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.protocol.Directions.Arrow
import kotlin.math.*

private val Dark = darkColorScheme(
    primary = Color(0xFF4FDBE0), secondary = Color(0xFF4FDBE0), onPrimary = Color(0xFF06282A), primaryContainer = Color(0xFF1D3E41), onPrimaryContainer = Color(0xFF9BF0F3), secondaryContainer = Color(0xFF1D3E41), onSecondaryContainer = Color(0xFF9BF0F3),
    background = Color(0xFF0E1314), onBackground = Color(0xFFEAF1F1), surface = Color(0xFF0E1314), onSurface = Color(0xFFEAF1F1),
    surfaceContainer = Color(0xFF171E20), surfaceContainerHigh = Color(0xFF1B2426), surfaceContainerHighest = Color(0xFF20292C), onSurfaceVariant = Color(0xFF9DB0B2),
    outline = Color(0xFF5F7274), outlineVariant = Color(0xFF263033), error = Color(0xFFFFB4A8), errorContainer = Color(0xFF43201C), onErrorContainer = Color(0xFFFFDAD4))
private val Light = lightColorScheme(
    primary = Color(0xFF00696D), secondary = Color(0xFF00696D), onPrimary = Color.White, primaryContainer = Color(0xFFC3ECEE), onPrimaryContainer = Color(0xFF00373A), secondaryContainer = Color(0xFFC3ECEE), onSecondaryContainer = Color(0xFF00373A),
    background = Color(0xFFEFF4F4), onBackground = Color(0xFF141D1E), surface = Color(0xFFEFF4F4), onSurface = Color(0xFF141D1E),
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFDDE7E8), onSurfaceVariant = Color(0xFF4A5B5D),
    outline = Color(0xFF6F8284), outlineVariant = Color(0xFFD9E2E3), error = Color(0xFFB3261E), errorContainer = Color(0xFFFBE3E0), onErrorContainer = Color(0xFF5C120C))

/** The watch screen itself is always black, whatever the phone's theme. */
val WatchTeal = Color(0xFF4FDBE0)
val WatchRed = Color(0xFFFF5252)
val WatchGrey = Color(0xFF9DB0B2)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(if (isSystemInDarkTheme()) Dark else Light) {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }

/** One page: a title, an optional way back, and its content. */
@Composable
fun Page(title: String, back: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PageTitle(title, back)
        content()
    }
}

@Composable
fun PageTitle(title: String, back: (() -> Unit)?) = Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    if (back != null) IconButton(back, Modifier.offset(x = (-12).dp)) { Icon(Glyph.Back, "Back") }
    Text(title, Modifier.semantics { heading() }, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Group(label: String? = null, content: @Composable ColumnScope.() -> Unit) = Column {
    if (label != null) Text(label, Modifier.padding(start = 4.dp, bottom = 6.dp, top = 4.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer), content = content)
}

@Composable
fun Line() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun RowText(title: String, note: String?, modifier: Modifier) = Column(modifier) {
    Text(title, fontSize = 16.sp)
    if (note != null) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 19.sp)
}

@Composable
fun SwitchRow(title: String, on: Boolean, note: String? = null, enabled: Boolean = true, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = change)
        .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp).alpha(enabled),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
) {
    RowText(title, note, Modifier.weight(1f))
    Switch(on, null, enabled = enabled)
}

@Composable
fun LinkRow(title: String, value: String? = null, note: String? = null, enabled: Boolean = true, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(enabled, role = Role.Button, onClick = open).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp).alpha(enabled),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
) {
    RowText(title, note, Modifier.weight(1f))
    if (value != null) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
    Icon(Glyph.Next, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Modifier.alpha(enabled: Boolean) = graphicsLayer { alpha = if (enabled) 1f else 0.45f }

@Composable
fun Choice(options: List<String>, chosen: Int, enabled: Boolean = true, choose: (Int) -> Unit) =
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, label ->
            SegmentedButton(i == chosen, { choose(i) }, SegmentedButtonDefaults.itemShape(i, options.size), enabled = enabled) { Text(label) }
        }
    }

@Composable
fun Main(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, click: () -> Unit) =
    Button(click, modifier.heightIn(min = 50.dp), enabled, RoundedCornerShape(12.dp)) { Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

@Composable
fun Quiet(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, click: () -> Unit) =
    Button(click, modifier.heightIn(min = 50.dp), enabled, RoundedCornerShape(12.dp), ButtonDefaults.buttonColors(
        MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)) { Text(label, fontSize = 16.sp) }

@Composable
fun Hint(text: String) = Text(text, Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
fun Problem(text: String, action: String? = null, click: () -> Unit = {}) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }
) {
    Text(text, color = MaterialTheme.colorScheme.onErrorContainer, lineHeight = 21.sp)
    if (action != null) Main(action, Modifier.padding(top = 12.dp), click = click)
}

/** The same arrows as on the watch, on a 100 by 100 grid. */
private fun points(arrow: Arrow): List<Pair<Float, Float>> {
    val right = listOf(28f to 92f, 28f to 42f, 92f to 42f)
    val slight = listOf(36f to 94f, 36f to 56f, 76f to 14f)
    val sharp = listOf(26f to 94f, 26f to 20f, 78f to 74f)
    val keep = listOf(40f to 94f, 40f to 66f, 62f to 44f, 62f to 6f)
    val back = listOf(76f to 94f, 76f to 30f, 66f to 20f, 38f to 20f, 28f to 30f, 28f to 82f)
    fun flip(p: List<Pair<Float, Float>>) = p.map { (x, y) -> 100 - x to y }
    return when (arrow) {
        Arrow.STRAIGHT, Arrow.STRAIGHT_FAR -> listOf(50f to 94f, 50f to 6f)
        Arrow.LEFT -> flip(right); Arrow.SLIGHT_LEFT -> flip(slight); Arrow.SHARP_LEFT -> flip(sharp)
        Arrow.RIGHT -> right; Arrow.SLIGHT_RIGHT -> slight; Arrow.SHARP_RIGHT -> sharp
        Arrow.KEEP_LEFT -> flip(keep); Arrow.KEEP_RIGHT -> keep
        Arrow.U_TURN -> back; Arrow.U_TURN_RIGHT -> flip(back)
        Arrow.NONE, Arrow.OFF_ROUTE, Arrow.ROUNDABOUT -> emptyList()
    }
}

@Composable
fun TurnArrow(arrow: Arrow, size: Dp) = Canvas(Modifier.size(size)) {
    val k = this.size.width / 100
    val line = Stroke(13 * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (arrow) {
        Arrow.ROUNDABOUT -> drawCircle(WatchTeal, 22 * k, Offset(50 * k, 48 * k), style = Stroke(12 * k))
        Arrow.OFF_ROUTE -> { drawLine(WatchRed, Offset(24 * k, 24 * k), Offset(76 * k, 76 * k), 14 * k); drawLine(WatchRed, Offset(76 * k, 24 * k), Offset(24 * k, 76 * k), 14 * k) }
        Arrow.NONE -> drawCircle(WatchTeal, 10 * k)
        else -> {
            val p = points(arrow).map { Offset(it.first * k, it.second * k) }
            val tip = p.last(); val from = p[p.size - 2]
            val a = atan2(tip.y - from.y, tip.x - from.x)
            val body = Path().apply {
                moveTo(p[0].x, p[0].y)
                for (q in p.drop(1).dropLast(1)) lineTo(q.x, q.y)
                lineTo(tip.x - 20 * k * cos(a), tip.y - 20 * k * sin(a))
            }
            drawPath(body, WatchTeal, style = line)
            drawPath(Path().apply {
                moveTo(tip.x, tip.y)
                for (side in listOf(1, -1)) lineTo(tip.x - 26 * k * cos(a) + side * 21 * k * sin(a), tip.y - 26 * k * sin(a) - side * 21 * k * cos(a))
                close()
            }, WatchTeal)
        }
    }
}
