package info.cemu.cemu.emulation.layout

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import info.cemu.cemu.common.ui.localization.tr
import kotlin.math.roundToInt

/** Places [content] at [rect] (area fractions) inside an area of [areaW]x[areaH] pixels. */
@Composable
fun PlacedBox(
    rect: NormRect,
    areaW: Int,
    areaH: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val x = (rect.left * areaW).roundToInt()
    val y = (rect.top * areaH).roundToInt()
    val w = with(density) { (rect.width * areaW).roundToInt().toDp() }
    val h = with(density) { (rect.height * areaH).roundToInt().toDp() }
    content(modifier.offset { IntOffset(x, y) }.size(w, h))
}

/** The skin picture, letterboxed into the area. Drawn under the game screens. */
@Composable
fun SkinBackground(bitmap: Bitmap?, areaW: Int, areaH: Int) {
    Box(Modifier.fillMaxSize().background(Color.Black))
    if (bitmap == null) return
    val rect = fitRect(bitmap.width.toFloat(), bitmap.height.toFloat(), areaW.toFloat(), areaH.toFloat())
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    PlacedBox(rect, areaW, areaH) { m ->
        Image(bitmap = image, contentDescription = null, modifier = m, contentScale = ContentScale.FillBounds)
    }
}

private enum class Target { TV, PAD }

/**
 * Drag a screen to move it, drag its corner dot to resize it. The panel holds the
 * fine controls, the skin choices and Done/Cancel.
 */
@Composable
fun BoxWithConstraintsScope.LayoutEditorOverlay(
    areaW: Int,
    areaH: Int,
    layout: ScreenLayoutConfig,
    isPadVisible: Boolean,
    isAspectLocked: Boolean,
    onLayoutChange: (ScreenLayoutConfig) -> Unit,
    onPadVisibleChange: (Boolean) -> Unit,
    onAspectLockedChange: (Boolean) -> Unit,
    onUseBuiltinSkin: () -> Unit,
    onPickPicture: () -> Unit,
    onRemovePicture: () -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    var selected by remember { mutableStateOf(Target.TV) }
    var panelAtTop by remember { mutableStateOf(false) }
    val currentLayout by rememberUpdatedState(layout)
    val aspectLocked by rememberUpdatedState(isAspectLocked)

    fun rectOf(t: Target, l: ScreenLayoutConfig = currentLayout) = if (t == Target.TV) l.tv else l.pad
    fun update(t: Target, r: NormRect) {
        val l = currentLayout
        onLayoutChange(if (t == Target.TV) l.copy(tv = r) else l.copy(pad = r))
    }

    /** Resizes keeping the top-left corner; with the lock on, height follows width at 16:9. */
    fun resized(r: NormRect, newWidthPx: Float, newHeightPx: Float): NormRect {
        var w = newWidthPx.coerceAtLeast(NormRect.MIN_SIZE * areaW)
        var h = newHeightPx.coerceAtLeast(NormRect.MIN_SIZE * areaH)
        if (aspectLocked) h = w / WIIU_ASPECT
        // Keep inside the area.
        val maxW = (1f - r.left) * areaW
        val maxH = (1f - r.top) * areaH
        if (w > maxW) { w = maxW; if (aspectLocked) h = w / WIIU_ASPECT }
        if (h > maxH) { h = maxH; if (aspectLocked) w = h * WIIU_ASPECT }
        return NormRect(r.left, r.top, r.left + w / areaW, r.top + h / areaH)
    }

    val targets = if (isPadVisible) listOf(Target.TV, Target.PAD) else listOf(Target.TV)
    for (t in targets) {
        val r = rectOf(t)
        val isSel = t == selected
        val color = if (t == Target.TV) Color(0xFF7EC8FF) else Color(0xFFFFB36B)
        PlacedBox(r, areaW, areaH) { m ->
            Box(
                m.background(color.copy(alpha = if (isSel) 0.28f else 0.12f))
                    .border(BorderStroke(if (isSel) 3.dp else 1.5.dp, color))
                    .pointerInput(t) {
                        detectTapGestures { selected = t }
                    }
                    .pointerInput(t) {
                        detectDragGestures(onDragStart = { selected = t }) { change, drag ->
                            change.consume()
                            update(t, rectOf(t).moved(drag.x / areaW, drag.y / areaH).clamped())
                        }
                    }
            ) {
                Text(
                    if (t == Target.TV) tr("TV") else tr("GamePad"),
                    modifier = Modifier.align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                )
                // Corner handle for resizing.
                Box(
                    Modifier.align(Alignment.BottomEnd).size(34.dp)
                        .background(color, RoundedCornerShape(topStart = 12.dp))
                        .pointerInput(t) {
                            detectDragGestures(onDragStart = { selected = t }) { change, drag ->
                                change.consume()
                                val cur = rectOf(t)
                                update(t, resized(cur, cur.width * areaW + drag.x, cur.height * areaH + drag.y))
                            }
                        }
                )
            }
        }
    }

    // Control panel.
    val step = 0.005f
    fun nudge(dx: Float = 0f, dy: Float = 0f) {
        update(selected, rectOf(selected).moved(dx, dy).clamped())
    }
    fun grow(f: Float) {
        val r = rectOf(selected)
        val nw = r.width * areaW * f
        // Grow around the centre.
        val grown = resized(r, nw, r.height * areaH * f)
        val dx = (r.width - grown.width) / 2
        val dy = (r.height - grown.height) / 2
        update(selected, grown.moved(dx, dy).clamped())
    }

    Surface(
        modifier = Modifier.align(if (panelAtTop) Alignment.TopCenter else Alignment.BottomCenter)
            .padding(8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 4.dp,
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val r = rectOf(selected)
            Text(
                tr("Editing: {0} · {1} × {2} px",
                    if (selected == Target.TV) tr("TV") else tr("GamePad"),
                    (r.width * areaW).roundToInt().toString(), (r.height * areaH).roundToInt().toString()
                ),
                fontSize = 13.sp,
            )
            PanelRow {
                Chip(tr("TV"), selected == Target.TV) { selected = Target.TV }
                Chip(tr("GamePad"), selected == Target.PAD, enabled = isPadVisible) { selected = Target.PAD }
                Chip(if (isPadVisible) tr("Hide GamePad") else tr("Show GamePad"), false) {
                    onPadVisibleChange(!isPadVisible)
                    if (isPadVisible) selected = Target.TV
                }
                Chip(if (isAspectLocked) tr("Shape: 16:9") else tr("Shape: Free"), false) {
                    onAspectLockedChange(!isAspectLocked)
                }
            }
            PanelRow {
                Chip("◀", false) { nudge(dx = -step) }
                Chip("▶", false) { nudge(dx = step) }
                Chip("▲", false) { nudge(dy = -step) }
                Chip("▼", false) { nudge(dy = step) }
                Chip("−", false) { grow(0.98f) }
                Chip("+", false) { grow(1.02f) }
                Chip(tr("Center"), false) {
                    val c = rectOf(selected)
                    update(selected, c.moved(0.5f - (c.left + c.right) / 2, 0f).clamped())
                }
                Chip(tr("Swap"), false, enabled = isPadVisible) {
                    val l = currentLayout
                    onLayoutChange(l.copy(tv = l.pad, pad = l.tv))
                }
            }
            PanelRow {
                val builtin = layout.skin?.startsWith(BUILTIN_PREFIX) == true
                Chip(tr("Lavender skin"), builtin) { onUseBuiltinSkin() }
                Chip(tr("Pick picture"), layout.skin != null && !builtin) { onPickPicture() }
                Chip(tr("No skin"), layout.skin == null) { onRemovePicture() }
                Chip(tr("Reset"), false) { onReset() }
                Chip(tr("Move panel"), false) { panelAtTop = !panelAtTop }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = onCancel) { Text(tr("Cancel")) }
                Box(Modifier.size(8.dp))
                FilledTonalButton(onClick = onDone) { Text(tr("Done")) }
            }
        }
    }
}

@Composable
private fun PanelRow(content: @Composable () -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun Chip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    if (selected) {
        FilledTonalButton(onClick = onClick, enabled = enabled) { Text(label, fontSize = 13.sp) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled) { Text(label, fontSize = 13.sp) }
    }
}
