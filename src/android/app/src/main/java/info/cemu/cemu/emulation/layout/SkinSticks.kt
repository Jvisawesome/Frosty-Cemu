package info.cemu.cemu.emulation.layout

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Live positions of the left and right sticks, from the touch overlay and from a
 * physical controller, so the stick caps drawn on a skin can follow them.
 * Values are -1..1, +y = down.
 */
object SkinStickState {
    var touchLeft by mutableStateOf(Offset.Zero)
    var touchRight by mutableStateOf(Offset.Zero)
    var padLeft by mutableStateOf(Offset.Zero)
    var padRight by mutableStateOf(Offset.Zero)

    val left get() = if (touchLeft != Offset.Zero) touchLeft else padLeft
    val right get() = if (touchRight != Offset.Zero) touchRight else padRight

    private fun dz(v: Float) = if (abs(v) < 0.08f) 0f else v

    /** Called for every motion event from a physical controller. */
    fun onControllerMotion(event: MotionEvent) {
        val i = event.actionIndex
        padLeft = Offset(dz(event.getAxisValue(MotionEvent.AXIS_X, i)), dz(event.getAxisValue(MotionEvent.AXIS_Y, i)))
        padRight = Offset(dz(event.getAxisValue(MotionEvent.AXIS_Z, i)), dz(event.getAxisValue(MotionEvent.AXIS_RZ, i)))
    }
}

/** One stick of a skin, in skin pixels: centre, cap radius and how far the cap travels. */
@kotlinx.serialization.Serializable
data class SkinStick(val side: String, val x: Int, val y: Int, val radius: Int, val travel: Int)

/**
 * Draws the stick caps of a built-in skin on top of the skin picture, moved by the
 * current stick positions. [area] is where the skin picture is drawn (area fractions).
 */
@Composable
fun SkinSticks(info: SkinInfo, area: NormRect, areaW: Int, areaH: Int, capBitmap: android.graphics.Bitmap? = null) {
    if (info.sticks.isEmpty()) return
    val left = SkinStickState.left
    val right = SkinStickState.right
    val cap = androidx.compose.runtime.remember(capBitmap) { capBitmap?.asImageBitmap() }
    Canvas(Modifier.fillMaxSize()) {
        val sx = area.width * areaW / info.width
        val sy = area.height * areaH / info.height
        val ox = area.left * areaW
        val oy = area.top * areaH
        for (stick in info.sticks) {
            var v = if (stick.side == "right") right else left
            val n = sqrt(v.x * v.x + v.y * v.y)
            if (n > 1f) v = Offset(v.x / n, v.y / n)
            val c = Offset(ox + (stick.x + v.x * stick.travel) * sx, oy + (stick.y + v.y * stick.travel) * sy)
            val r = stick.radius * sx
            if (cap != null) {
                drawImage(
                    cap,
                    dstOffset = androidx.compose.ui.unit.IntOffset((c.x - r).toInt(), (c.y - r).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize((2 * r).toInt(), (2 * r).toInt()),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                )
            } else {
                drawStickCap(c, r)
            }
        }
    }
}

/** A matte lavender stick cap lit from the top left, matching the built-in skin. */
private fun DrawScope.drawStickCap(c: Offset, r: Float) {
    // Soft shadow below.
    drawCircle(Color(0x55000000), r * 1.02f, c + Offset(r * 0.06f, r * 0.10f))
    // Cap body.
    drawCircle(
        Brush.linearGradient(
            listOf(Color(0xFFCFC3E6), Color(0xFFAE9FCC), Color(0xFF9585B5)),
            start = c - Offset(r, r), end = c + Offset(r, r),
        ), r, c,
    )
    // Rim.
    drawCircle(Color(0xFF7D6E9C), r, c, style = Stroke(r * 0.05f))
    // Concave thumb rest.
    drawCircle(
        Brush.linearGradient(
            listOf(Color(0xFF9A8BB9), Color(0xFFB9ABD5), Color(0xFFCBC0E2)),
            start = c - Offset(r * 0.7f, r * 0.7f), end = c + Offset(r * 0.7f, r * 0.7f),
        ), r * 0.72f, c,
    )
    // Grip ring.
    drawCircle(Color(0x33FFFFFF), r * 0.72f, c, style = Stroke(r * 0.04f))
}
