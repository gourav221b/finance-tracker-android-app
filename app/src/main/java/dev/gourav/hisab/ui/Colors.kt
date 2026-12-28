package dev.gourav.hisab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Category

private class Swatch(val name: String, val color: Color)

/** The ready-made colours. A saved colour is either a place in this list or, when negative, a colour of the person's own. */
private val swatches = listOf(
    Swatch("Green", Color(0xFF3F9A6A)), Swatch("Orange", Color(0xFFD9722E)), Swatch("Blue", Color(0xFF2F7FC9)), Swatch("Olive", Color(0xFF8A8A1F)),
    Swatch("Purple", Color(0xFF8E5BC4)), Swatch("Brown", Color(0xFF8A5A3C)), Swatch("Mustard", Color(0xFFC9950F)), Swatch("Indigo", Color(0xFF4656C2)),
    Swatch("Rose", Color(0xFFD24B6A)), Swatch("Magenta", Color(0xFFB8429E)), Swatch("Teal", Color(0xFF13908F)), Swatch("Grey", Color(0xFF6E7685)),
    Swatch("Sky", Color(0xFF4BA3DB)), Swatch("Lime", Color(0xFF74A32B)), Swatch("Red", Color(0xFFC23B35)), Swatch("Lavender", Color(0xFFA38BE0)),
    Swatch("Coral", Color(0xFFE8806A)), Swatch("Forest", Color(0xFF2C6B47)), Swatch("Plum", Color(0xFF74386E)), Swatch("Navy", Color(0xFF2B4478)),
    Swatch("Mint", Color(0xFF4DB899)), Swatch("Pink", Color(0xFFE07FB0)), Swatch("Sand", Color(0xFFB79A72)), Swatch("Slate", Color(0xFF4A5A66)),
)

fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return if (x > y) x / y else y / x
}

/** Keeps the chosen colour, moving it only as far as it takes to be seen against the page. */
private fun visible(color: Color, paper: Color, dark: Boolean, least: Float = 2.2f): Color {
    var c = color
    repeat(14) { if (contrast(c, paper) < least) c = lerp(c, if (dark) Color.White else Color.Black, 0.09f) }
    return c
}

private fun shown(value: Int, paper: Color, dark: Boolean): Color {
    if (value < 0) return visible(Color(value), paper, dark)
    val c = swatches[value % swatches.size].color
    return visible(if (dark) lerp(c, Color.White, 0.28f) else c, paper, dark)
}

/** The colour of a category or account, the same everywhere it appears. */
@Composable
fun markColor(value: Int): Color {
    val ink = LocalInk.current
    return remember(value, ink) { shown(value, ink.paper, ink.dark) }
}

/** Black or white, whichever reads better on [back]. White wins when both would do. */
fun inkOn(back: Color): Color = if (contrast(Color.White, back) >= 2.9f) Color.White else Color(0xFF15182A)

private fun hex(value: Int) = "%06X".format((if (value < 0) value else swatches[value % swatches.size].color.toArgb()) and 0xFFFFFF)

/** The first ready-made colour that no category of this kind uses yet. */
fun freeColor(state: AppState, like: Category? = null): Int {
    val used = state.categories.filter { !it.archived && (like == null || it.type == like.type) }.map { it.color }.toSet()
    return swatches.indices.firstOrNull { it !in used } ?: 0
}

/** Names the other categories of the same kind with this colour, since they'd look alike in a chart. */
fun sameColor(state: AppState, value: Int, type: dev.gourav.hisab.core.TxType, except: Long): String? = state.categories
    .filter { it.id != except && !it.archived && it.type == type && it.color == value }.map { it.name }
    .takeIf { it.isNotEmpty() }?.let { "${it.take(2).joinToString(" and ")} ${if (it.size == 1) "uses" else "use"} this too. A different colour is easier to tell apart in charts." }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorGrid(value: Int, note: String? = null, icon: ImageVector? = null, onPick: (Int) -> Unit) {
    val c = LocalInk.current
    var custom by rememberSaveable { mutableStateOf(false) }
    Column {
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 6) {
            swatches.indices.forEach { i ->
                val color = markColor(i)
                Box(Modifier.weight(1f).height(50.dp).selectable(i == value, role = Role.RadioButton) { onPick(i) }.semantics { contentDescription = swatches[i].name }, Alignment.Center) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(color), Alignment.Center) { if (i == value) Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = inkOn(color)) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).selectable(value < 0, role = Role.Button) { custom = true }.height(54.dp).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            val mine = value < 0
            Box(Modifier.size(36.dp).clip(CircleShape).then(if (mine) Modifier.background(markColor(value)) else Modifier.background(Brush.sweepGradient(rainbow))), Alignment.Center) {
                Icon(if (mine) Icons.Outlined.Check else Icons.Outlined.Add, null, Modifier.size(20.dp), tint = if (mine) inkOn(markColor(value)) else Color.White)
            }
            Spacer(Modifier.width(14.dp))
            Text(if (mine) "Your colour, #${hex(value)}" else "Mix your own", style = MaterialTheme.typography.bodyLarge)
        }
        if (note != null) Text(note, Modifier.padding(horizontal = 9.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = c.soft)
    }
    if (custom) MixDialog(value, icon ?: iconOf("star"), { custom = false }) { custom = false; onPick(it) }
}

private val rainbow = (0..6).map { Color.hsv(it * 60f % 360f, 0.62f, 0.86f) }

/** Any colour at all, with a preview of how it will look on the light and the dark page. */
@Composable
private fun MixDialog(start: Int, icon: ImageVector, onClose: () -> Unit, onPick: (Int) -> Unit) {
    val first = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(if (start < 0) start else swatches[start % swatches.size].color.toArgb(), it) } }
    var hue by rememberSaveable { mutableFloatStateOf(first[0]) }
    var strength by rememberSaveable { mutableFloatStateOf(first[1]) }
    var light by rememberSaveable { mutableFloatStateOf(first[2]) }
    var typed by rememberSaveable { mutableStateOf(hex(start)) }
    val color = Color.hsv(hue.coerceIn(0f, 360f), strength, light)
    val value = color.toArgb()
    fun moved() { typed = hex(Color.hsv(hue.coerceIn(0f, 360f), strength, light).toArgb()) }
    AlertDialog(
        onClose, { TextButton({ onPick(value) }) { Text("Use this colour") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } },
        title = { Text("Mix your own", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    Preview(value, icon, "Light", lightPaper, false, Modifier.weight(1f))
                    Preview(value, icon, "Dark", darkPaper, true, Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                Mix("Colour", hue, 0f..360f, (0..6).map { Color.hsv((it * 60f).coerceAtMost(359f), 0.8f, 0.9f) }) { hue = it; moved() }
                Mix("Strength", strength, 0f..1f, listOf(Color.hsv(hue.coerceIn(0f, 360f), 0f, light), Color.hsv(hue.coerceIn(0f, 360f), 1f, light))) { strength = it; moved() }
                Mix("Brightness", light, 0f..1f, listOf(Color.Black, Color.hsv(hue.coerceIn(0f, 360f), strength, 1f))) { light = it; moved() }
                OutlinedTextField(
                    typed, { t ->
                        typed = t.removePrefix("#").filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' }.take(6).uppercase()
                        if (typed.length == 6) {
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(typed.toInt(16) or (0xFF shl 24), hsv)
                            hue = hsv[0]; strength = hsv[1]; light = hsv[2]
                        }
                    }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Colour code") }, prefix = { Text("#") }, singleLine = true,
                )
            }
        },
    )
}

private val lightPaper = Color(0xFFF3F5FA)
private val darkPaper = Color(0xFF14172A)

@Composable
private fun Preview(value: Int, icon: ImageVector, name: String, paper: Color, dark: Boolean, modifier: Modifier) {
    val color = shown(value, paper, dark)
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(paper).border(1.dp, LocalInk.current.line, RoundedCornerShape(12.dp)).padding(12.dp).semantics(mergeDescendants = true) { contentDescription = "$name preview" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(color), Alignment.Center) { Icon(icon, null, Modifier.size(18.dp), tint = inkOn(color)) }
            Spacer(Modifier.width(10.dp))
            Text(name, style = MaterialTheme.typography.labelMedium, color = if (dark) Color(0xFFE7E9F6) else Color(0xFF1B2142))
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth(0.8f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Mix(name: String, value: Float, range: ClosedFloatingPointRange<Float>, colors: List<Color>, onChange: (Float) -> Unit) {
    Text(name, style = MaterialTheme.typography.labelMedium, color = LocalInk.current.soft)
    Slider(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = name }, valueRange = range, track = {
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Brush.horizontalGradient(colors)))
    })
}

/** Changes one category's colour from wherever the person is looking at it. */
@Composable
fun CategoryColorDialog(state: AppState, category: Category, onClose: () -> Unit, onSave: (Int) -> Unit) {
    var value by rememberSaveable { mutableIntStateOf(category.color) }
    AlertDialog(
        onClose, { TextButton({ onSave(value) }) { Text("Save colour") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } },
        title = { Row(verticalAlignment = Alignment.CenterVertically) { Dot(iconOf(category.icon), markColor(value), 40.dp); Spacer(Modifier.width(12.dp)); Text(category.name, style = MaterialTheme.typography.titleLarge) } },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { ColorGrid(value, sameColor(state, value, category.type, category.id), iconOf(category.icon)) { value = it } } },
    )
}
