package info.cemu.cemu.emulation.layout

import android.content.Context
import info.cemu.cemu.common.settings.InputOverlayRect
import info.cemu.cemu.common.settings.OverlayInputConfig
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.max
import kotlin.math.min

fun NormRect.toPixels(areaW: Int, areaH: Int) = android.graphics.Rect(
    (left * areaW).toInt(), (top * areaH).toInt(), (right * areaW).toInt(), (bottom * areaH).toInt()
)

/** A rectangle in fractions of the emulation area (0..1 on both axes). */
@Serializable
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    fun moved(dx: Float, dy: Float) = NormRect(left + dx, top + dy, right + dx, bottom + dy)

    /** Keeps the rectangle inside the area, moving it rather than shrinking it where possible. */
    fun clamped(): NormRect {
        val w = min(width, 1f).coerceAtLeast(MIN_SIZE)
        val h = min(height, 1f).coerceAtLeast(MIN_SIZE)
        val l = left.coerceIn(0f, 1f - w)
        val t = top.coerceIn(0f, 1f - h)
        return NormRect(l, t, l + w, t + h)
    }

    companion object {
        const val MIN_SIZE = 0.05f
    }
}

/** Where the TV and GamePad screens go, and what is drawn behind them, for one area size. */
@Serializable
data class ScreenLayoutConfig(
    val tv: NormRect,
    val pad: NormRect,
    /** null = no picture, "builtin:<name>" = a skin shipped in assets, otherwise an absolute file path. */
    val skin: String? = null,
)

@Serializable
data class ScreenLayoutSettings(
    val isPadVisible: Boolean = true,
    /** Keeps both screens at the Wii U's 16:9 while resizing. */
    val isAspectLocked: Boolean = true,
    /** One layout per area size ("WIDTHxHEIGHT" in pixels), so folded and unfolded can differ. */
    val layouts: Map<String, ScreenLayoutConfig> = emptyMap(),
)

fun layoutKey(widthPx: Int, heightPx: Int) = "${widthPx}x${heightPx}"

const val WIIU_ASPECT = 16f / 9f

/** Screen positions of a skin, in the skin image's own pixels. */
@Serializable
data class SkinInfo(
    val name: String,
    val width: Int,
    val height: Int,
    val tv: List<Int>,
    val pad: List<Int>,
    /** Stick caps drawn live over the picture (see SkinSticks). */
    val sticks: List<SkinStick> = emptyList(),
    /** Picture of one stick cap (asset name), drawn at each stick and moved live. */
    val stickImage: String? = null,
    /** TV-only skins have no GamePad screen; the GamePad stays hidden while one is in use. */
    val tvOnly: Boolean = false,
    /** Touch controls lined up with the picture: OverlayInputConfig name to [x, y, w, h]. */
    val buttons: Map<String, List<Int>> = emptyMap(),
)

const val BUILTIN_PREFIX = "builtin:"
const val DEFAULT_SKIN = BUILTIN_PREFIX + "lavender_slate"
const val TV_ONLY_SKIN = BUILTIN_PREFIX + "lavender_slate_tv"

/** The built-in skin that fits an area: TV + GamePad upright, TV only sideways (null = too wide). */
fun builtinSkinFor(areaW: Int, areaH: Int): String? {
    val aspect = areaW.toFloat() / max(areaH, 1)
    return when {
        aspect < 0.95f -> DEFAULT_SKIN
        aspect < 1.7f -> TV_ONLY_SKIN
        else -> null
    }
}

private val json = Json { ignoreUnknownKeys = true }

object Skins {
    private val infoCache = HashMap<String, SkinInfo?>()

    fun info(context: Context, skin: String?): SkinInfo? {
        if (skin == null || !skin.startsWith(BUILTIN_PREFIX)) return null
        return infoCache.getOrPut(skin) {
            val name = skin.removePrefix(BUILTIN_PREFIX)
            runCatching {
                context.assets.open("skins/$name.json").use {
                    json.decodeFromString<SkinInfo>(it.readBytes().decodeToString())
                }
            }.getOrNull()
        }
    }

    /** Loads the skin picture, scaled down to roughly the area size to save memory. */
    fun loadBitmap(context: Context, skin: String?, maxW: Int, maxH: Int): Bitmap? {
        if (skin == null) return null
        return runCatching {
            val open = {
                if (skin.startsWith(BUILTIN_PREFIX))
                    context.assets.open("skins/${skin.removePrefix(BUILTIN_PREFIX)}.png")
                else
                    File(skin).inputStream()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open().use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxW && bounds.outHeight / (sample * 2) >= maxH) sample *= 2
            open().use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull()
    }

    fun loadStickBitmap(context: Context, info: SkinInfo): Bitmap? {
        val name = info.stickImage ?: return null
        return runCatching { context.assets.open("skins/$name").use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }

    /** Copies a picked picture into app storage so it survives the original being moved. */
    fun importPicture(context: Context, uri: android.net.Uri, key: String): String? = runCatching {
        val dir = File(context.filesDir, "skins").apply { mkdirs() }
        val out = File(dir, "custom_${key}_${System.currentTimeMillis()}.img")
        context.contentResolver.openInputStream(uri)!!.use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        // Remove older pictures for this area size.
        dir.listFiles()?.filter { it.name.startsWith("custom_${key}_") && it != out }?.forEach { it.delete() }
        out.absolutePath
    }.getOrNull()
}

/** Where a picture of size [imgW]x[imgH] lands when fitted (letterboxed) into an [areaW]x[areaH] area. */
fun fitRect(imgW: Float, imgH: Float, areaW: Float, areaH: Float): NormRect {
    val scale = min(areaW / imgW, areaH / imgH)
    val w = imgW * scale / areaW
    val h = imgH * scale / areaH
    return NormRect((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
}

/** Converts a skin's pixel rectangle into area fractions, given where the skin picture is drawn. */
private fun skinRect(info: SkinInfo, r: List<Int>, area: NormRect): NormRect {
    val l = area.left + area.width * r[0] / info.width
    val t = area.top + area.height * r[1] / info.height
    return NormRect(l, t, l + area.width * r[2] / info.width, t + area.height * r[3] / info.height)
}

fun layoutForSkin(info: SkinInfo, areaW: Int, areaH: Int, skin: String): ScreenLayoutConfig {
    val area = fitRect(info.width.toFloat(), info.height.toFloat(), areaW.toFloat(), areaH.toFloat())
    return ScreenLayoutConfig(tv = skinRect(info, info.tv, area), pad = skinRect(info, info.pad, area), skin = skin)
}

/** The layout used before the person has edited anything for this area size. */
fun defaultLayout(context: Context, areaW: Int, areaH: Int): ScreenLayoutConfig {
    val aspect = areaW.toFloat() / max(areaH, 1)
    // An unfolded Fold: upright gets the 3DS-style skin (TV on top, GamePad below),
    // sideways gets the TV-only skin.
    builtinSkinFor(areaW, areaH)?.let { skin ->
        Skins.info(context, skin)?.let { return layoutForSkin(it, areaW, areaH, skin) }
    }
    if (aspect < 0.95f) return stackedLayout(areaW, areaH)
    // Wide areas: TV fills the height, GamePad sits in the bottom right corner.
    val tv = fit16x9(areaW, areaH, NormRect(0f, 0f, 1f, 1f))
    val padH = 0.3f
    val padW = padH * areaH * WIIU_ASPECT / areaW
    return ScreenLayoutConfig(tv = tv, pad = NormRect(1f - padW, 1f - padH, 1f, 1f))
}

fun stackedLayout(areaW: Int, areaH: Int): ScreenLayoutConfig {
    val tv = fit16x9(areaW, areaH, NormRect(0f, 0f, 1f, 0.55f))
    val pad = fit16x9(areaW, areaH, NormRect(0.15f, 0.57f, 0.85f, 1f))
    return ScreenLayoutConfig(tv = tv, pad = pad)
}

/** The largest 16:9 rectangle centred inside [box]. */
fun fit16x9(areaW: Int, areaH: Int, box: NormRect): NormRect {
    val boxW = box.width * areaW
    val boxH = box.height * areaH
    val w: Float
    val h: Float
    if (boxW / boxH > WIIU_ASPECT) {
        h = boxH; w = h * WIIU_ASPECT
    } else {
        w = boxW; h = w / WIIU_ASPECT
    }
    val cx = (box.left + box.right) / 2
    val cy = (box.top + box.bottom) / 2
    val nw = w / areaW
    val nh = h / areaH
    return NormRect(cx - nw / 2, cy - nh / 2, cx + nw / 2, cy + nh / 2)
}

/** Pixel rectangles (in the emulation area) of the controls a skin draws, for the touch overlay. */
fun skinButtonRects(info: SkinInfo, areaW: Int, areaH: Int): Map<OverlayInputConfig, InputOverlayRect> {
    val area = fitRect(info.width.toFloat(), info.height.toFloat(), areaW.toFloat(), areaH.toFloat())
    val sx = area.width * areaW / info.width
    val sy = area.height * areaH / info.height
    val ox = area.left * areaW
    val oy = area.top * areaH
    return info.buttons.mapNotNull { (name, r) ->
        val config = runCatching { OverlayInputConfig.valueOf(name) }.getOrNull()
            ?: return@mapNotNull null
        val left = (ox + r[0] * sx).toInt()
        val top = (oy + r[1] * sy).toInt()
        config to InputOverlayRect(
            left, top, (left + r[2] * sx).toInt(), (top + r[3] * sy).toInt()
        )
    }.toMap()
}
