package dev.gourav.hisab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gourav.hisab.core.Period
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class Part(val name: String, val icon: ImageVector, val amount: Long, val color: Color)

/**
 * Where the money went, as a ring in each category's own colour. Slices also carry their icon and sit
 * apart from each other, so two similar colours are never the only clue. Tapping one puts its figures in the middle.
 */
@Composable
fun Ring(parts: List<Part>, selected: Int?, onSelect: (Int?) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalInk.current
    val money = LocalMoney.current
    val total = parts.sumOf { it.amount }.coerceAtLeast(1)
    val sweeps = parts.map { it.amount * 360f / total }
    val starts = sweeps.runningFold(-90f) { a, s -> a + s }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 14.dp), Alignment.Center) {
        val side = minOf(maxWidth, 270.dp)
        val thick = 42.dp
        Box(Modifier.size(side), Alignment.Center) {
            Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = "Spending by category. " + parts.joinToString(", ") { "${it.name} ${it.amount * 100 / total} percent" } }
                    .pointerInput(parts) {
                        detectTapGestures { p ->
                            val dx = p.x - size.width / 2f
                            val dy = p.y - size.height / 2f
                            val r = hypot(dx, dy)
                            if (r < size.width / 2f - thick.toPx() * 1.4f || r > size.width / 2f + 12.dp.toPx()) { onSelect(null); return@detectTapGestures }
                            var angle = (atan2(dy, dx) * 180 / PI).toFloat()
                            if (angle < -90f) angle += 360f
                            val hit = parts.indices.lastOrNull { angle >= starts[it] }
                            onSelect(if (hit == selected) null else hit)
                        }
                    },
            ) {
                val w = thick.toPx()
                val box = Size(size.width - w, size.height - w)
                val radius = box.width / 2
                val gap = if (parts.size > 1) (2.5.dp.toPx() / radius * 180 / PI).toFloat() else 0f
                parts.indices.forEach { i ->
                    val color = if (selected == null || i == selected) parts[i].color else parts[i].color.copy(alpha = 0.26f).compositeOver(c.paper)
                    drawArc(color, starts[i] + gap / 2, (sweeps[i] - gap).coerceAtLeast(0.6f), false, Offset(w / 2, w / 2), box, style = Stroke(w))
                }
            }
            parts.forEachIndexed { i, p ->
                if (sweeps[i] >= 22f) {
                    val angle = (starts[i] + sweeps[i] / 2) * PI / 180
                    val r = (side - thick) / 2
                    Icon(p.icon, null, Modifier.offset(r * cos(angle).toFloat(), r * sin(angle).toFloat()).size(21.dp), tint = if (selected == null || i == selected) inkOn(p.color) else c.soft)
                }
            }
            Column(Modifier.widthIn(max = side - thick * 2 - 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val p = selected?.let(parts::getOrNull)
                Text(p?.name ?: "Spent", style = MaterialTheme.typography.bodyMedium, color = c.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(money.format(p?.amount ?: total), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                Text(if (p != null) "${p.amount * 100 / total}% of spending" else "Tap a slice", style = MaterialTheme.typography.bodySmall, color = c.soft, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Running total through the period, against the one before it. Slide along it to compare any day. */
@Composable
fun RunningTotal(now: LongArray, before: LongArray, period: Period, today: LocalDate, limit: Long?, nowName: String, beforeName: String) {
    val c = LocalInk.current
    val money = LocalMoney.current
    val gone = if (today in period) period.daysGone(today) else now.size
    fun sums(a: LongArray) = LongArray(a.size).also { s -> var t = 0L; a.forEachIndexed { i, v -> t += v; s[i] = t } }
    val a = remember(now) { sums(now) }
    val b = remember(before) { sums(before) }
    var picked by remember(period) { mutableIntStateOf(-1) }
    val day = if (picked in now.indices) picked else (gone - 1).coerceIn(0, now.lastIndex)
    val beforeAt = b.getOrElse(day) { b.lastOrNull() ?: 0L }
    val hasBefore = b.lastOrNull()?.let { it > 0 } == true
    val reach = maxOf(a.getOrElse(gone - 1) { 0L }, b.lastOrNull() ?: 0L).coerceAtLeast(1)
    // A limit far above the lines would squash them, so it only joins the chart when it is close.
    val line = limit?.takeIf { it > 0 && it <= reach * 2 }
    val top = maxOf(reach, line ?: 0L) * 1.06f

    Column(Modifier.fillMaxWidth().padding(horizontal = Edge)) {
        Text("By ${friendlyDay(period.start.plusDays(day.toLong()), today).let { if (it == "Today" || it == "Yesterday") it.lowercase() else it }}", style = MaterialTheme.typography.bodyMedium, color = c.soft)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(22.dp)) {
            Key(c.accent, nowName, if (day < gone) money.format(a[day]) else "Not yet")
            if (hasBefore) Key(c.soft, beforeName, money.format(beforeAt))
        }
        Canvas(
            Modifier.fillMaxWidth().height(170.dp).padding(top = 12.dp)
                .semantics { contentDescription = "Running total. $nowName ${money.format(a[(gone - 1).coerceAtLeast(0)])}, $beforeName ${money.format(beforeAt)} by the same day" }
                .pointerInput(now.size) { detectTapGestures { picked = (it.x / size.width * now.size).toInt().coerceIn(now.indices) } }
                .pointerInput(now.size) { detectHorizontalDragGestures { change, _ -> change.consume(); picked = (change.position.x / size.width * now.size).toInt().coerceIn(now.indices) } },
        ) {
            val step = size.width / (now.size - 1).coerceAtLeast(1)
            val h = size.height - 4.dp.toPx()
            fun y(v: Long) = h - v / top * h
            drawLine(c.line, Offset(0f, h), Offset(size.width, h), 1.dp.toPx())
            if (line != null) drawLine(c.soft.copy(alpha = .7f), Offset(0f, y(line)), Offset(size.width, y(line)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
            fun path(v: LongArray, n: Int) = Path().apply { for (i in 0 until n) { val x = i * step; if (i == 0) moveTo(x, y(v[i])) else lineTo(x, y(v[i])) } }
            if (hasBefore) drawPath(path(b, minOf(b.size, now.size)), c.soft.copy(alpha = .55f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (gone > 0) {
                val fill = path(a, gone).apply { lineTo((gone - 1) * step, h); lineTo(0f, h); close() }
                drawPath(fill, c.accent.copy(alpha = .10f))
                drawPath(path(a, gone), c.accent, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            val x = day * step
            drawLine(c.soft.copy(alpha = .45f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
            fun dot(v: Long, color: Color) { drawCircle(c.paper, 6.dp.toPx(), Offset(x, y(v))); drawCircle(color, 4.dp.toPx(), Offset(x, y(v))) }
            if (hasBefore) dot(beforeAt, c.soft)
            if (day < gone) dot(a[day], c.accent)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(shortDay(period.start, today), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.soft)
            if (line != null) Text("Dashed line: your ${money.format(line)} limit", style = MaterialTheme.typography.bodySmall, color = c.soft)
            Text(shortDay(period.end.minusDays(1), today), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.soft, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun Key(color: Color, name: String, value: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(14.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(color))
    Spacer(Modifier.width(8.dp))
    Column {
        Text(name, style = MaterialTheme.typography.bodySmall, color = LocalInk.current.soft)
        Text(value, style = figures)
    }
}

/** Money in beside money out for six periods. The period being read is solid, and tapping another goes there. */
@Composable
fun InAndOut(data: List<Triple<Period, Long, Long>>, current: Period, label: (Period) -> String, onMove: (Int) -> Unit) {
    val c = LocalInk.current
    val money = LocalMoney.current
    val shown = data.firstOrNull { it.first.start == current.start } ?: data.last()
    val top = data.maxOf { maxOf(it.second, it.third) }.coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(22.dp)) {
            Key(c.good, "Received", money.format(shown.second))
            Key(c.accent, "Spent", money.format(shown.third))
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
            data.forEachIndexed { i, (p, into, out) ->
                val on = p.start == current.start
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onMove(data.lastIndex - i) }.semantics(mergeDescendants = true) { contentDescription = "${label(p)}: received ${money.format(into)}, spent ${money.format(out)}" }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.height(110.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
                        for ((v, color) in listOf(into to c.good, out to c.accent)) Box(Modifier.width(13.dp).height((110f * v / top).coerceAtLeast(2f).dp).background(if (on) color else color.copy(alpha = .34f), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(label(p), style = MaterialTheme.typography.labelSmall, color = if (on) c.ink else c.soft, maxLines = 1)
                }
            }
        }
    }
}

/** One measure over six periods. */
@Composable
fun Trend(data: List<Pair<Period, Long>>, current: Period, label: (Period) -> String, color: Color = LocalInk.current.accent, onMove: (Int) -> Unit) {
    val c = LocalInk.current
    val money = LocalMoney.current
    val top = data.maxOf { it.second }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 14.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
        data.forEachIndexed { i, (p, v) ->
            val on = p.start == current.start
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onMove(data.lastIndex - i) }.semantics(mergeDescendants = true) { contentDescription = "${label(p)}, ${money.format(v)}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (v == 0L) "" else money.compact(v), style = MaterialTheme.typography.labelSmall, color = if (on) c.ink else c.soft, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth(0.62f).height((84f * v / top).coerceAtLeast(2f).dp).background(if (on) color else color.copy(alpha = 0.34f), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                Spacer(Modifier.height(6.dp))
                Text(label(p), style = MaterialTheme.typography.labelSmall, color = if (on) c.ink else c.soft, maxLines = 1)
            }
        }
    }
}

/** One category through every period of a [Stack]. */
class Layer(val name: String, val color: Color, val amounts: List<Long>)

/** What each period was made of, in the categories' own colours. Tapping a name in the key singles that category out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Stack(periods: List<Period>, layers: List<Layer>, current: Period, label: (Period) -> String, onMove: (Int) -> Unit) {
    val c = LocalInk.current
    val money = LocalMoney.current
    var single by remember(layers.map { it.name }) { mutableStateOf<Int?>(null) }
    val totals = periods.indices.map { i -> layers.sumOf { it.amounts[i] } }
    val shown = single?.let { layers[it].amounts } ?: totals
    val top = shown.max().coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
            periods.forEachIndexed { i, p ->
                val on = p.start == current.start
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onMove(periods.lastIndex - i) }
                        .semantics(mergeDescendants = true) { contentDescription = "${label(p)}, ${money.format(shown[i])}. " + layers.filter { it.amounts[i] > 0 }.joinToString(", ") { "${it.name} ${money.format(it.amounts[i])}" } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (shown[i] == 0L) "" else money.compact(shown[i]), style = MaterialTheme.typography.labelSmall, color = if (on) c.ink else c.soft, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Column(Modifier.fillMaxWidth(0.66f).height(150.dp), Arrangement.Bottom) {
                        val parts = layers.indices.filter { (single == null || it == single) && layers[it].amounts[i] > 0 }
                        // The first category is the largest and stands on the baseline.
                        parts.asReversed().forEachIndexed { n, k ->
                            val h = (144f * layers[k].amounts[i] / top).coerceAtLeast(2f)
                            Box(Modifier.fillMaxWidth().height(h.dp).background(layers[k].color.copy(alpha = if (on) 1f else 0.62f).compositeOver(c.paper), if (n == 0) RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp) else RoundedCornerShape(0.dp)))
                            if (k != parts.first()) Spacer(Modifier.height(1.5.dp))
                        }
                        if (parts.isEmpty()) Box(Modifier.fillMaxWidth().height(2.dp).background(c.line))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(label(p), style = MaterialTheme.typography.labelSmall, color = if (on) c.ink else c.soft, maxLines = 1)
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(6.dp)) {
            layers.forEachIndexed { k, l ->
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).background(if (k == single) c.wash else c.paper).selectable(k == single, role = Role.Button) { single = if (k == single) null else k }.heightIn(min = 44.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(l.color))
                    Spacer(Modifier.width(7.dp))
                    Text(l.name, style = MaterialTheme.typography.labelMedium, color = if (single == null || k == single) c.ink else c.soft)
                }
            }
        }
    }
}
