package com.madhesh.watchlink.phone

import android.content.ContentResolver
import android.graphics.*
import android.net.Uri
import android.os.Build
import com.madhesh.watchlink.protocol.*
import com.madhesh.watchlink.protocol.Picture
import com.madhesh.watchlink.protocol.PhotoStyle.Companion.HEIGHT
import com.madhesh.watchlink.protocol.PhotoStyle.Companion.WIDTH
import java.time.LocalDate

/** Which part of the photo fills the screen: how far in, and what is in the middle, from 0 to 1. */
data class Crop(val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f) {
    /** Keeps the photo over the whole screen. */
    fun within(width: Int, height: Int): Crop {
        val z = zoom.coerceIn(1f, 6f)
        val k = scale(width, height, z)
        val halfX = minOf(0.5f, WIDTH / k / width / 2); val halfY = minOf(0.5f, HEIGHT / k / height / 2)
        return Crop(z, x.coerceIn(halfX, 1 - halfX), y.coerceIn(halfY, 1 - halfY))
    }
    companion object { fun scale(width: Int, height: Int, zoom: Float) = maxOf(WIDTH / width.toFloat(), HEIGHT / height.toFloat()) * zoom }
}

/** Draws a face from a photo. The preview on the phone uses the same pictures as the file for the watch. */
class PhotoFace(private val photo: Bitmap) {
    private val bold = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /** The photo, a soft shade behind the text, and the parts that never change. */
    fun background(canvas: Canvas, crop: Crop, style: PhotoStyle) {
        val c = crop.within(photo.width, photo.height)
        val k = Crop.scale(photo.width, photo.height, c.zoom)
        canvas.save(); canvas.clipRect(0, 0, WIDTH, HEIGHT)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(photo, Matrix().apply { setTranslate(-c.x * photo.width, -c.y * photo.height); postScale(k, k); postTranslate(WIDTH / 2f, HEIGHT / 2f) }, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        shade(canvas, style.clockY.toFloat(), style.clockY + style.blockHeight.toFloat(), style.ink)
        if (style.steps || style.battery) shade(canvas, style.factsY.toFloat(), style.factsY + PhotoStyle.FACT_H.toFloat(), style.ink)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.ink.argb }
        val y = style.factsY + PhotoStyle.FACT_H / 2f
        if (style.steps) foot(canvas, style.stepsX.toFloat(), y, p)
        if (style.battery) {
            val x = style.batteryX.toFloat()
            canvas.drawRoundRect(x + 25, y - 4, x + 29, y + 4, 2f, 2f, p)
            canvas.drawRoundRect(x + 5, y - 5, x + 18, y + 5, 2f, 2f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f
            canvas.drawRoundRect(x + 1.5f, y - 8.5f, x + 24, y + 8.5f, 4f, 4f, p)
        }
        canvas.restore()
    }

    private fun shade(canvas: Canvas, top: Float, bottom: Float, ink: PhotoStyle.Ink) {
        val base = if (ink == PhotoStyle.Ink.BLACK) 0xFFFFFF else 0
        val dark = base or (0x80 shl 24)
        val from = top - 50; val until = bottom + 50; val soft = 50 / (until - from)
        canvas.drawRect(0f, from + 2, WIDTH.toFloat(), until - 2, Paint().apply { shader = LinearGradient(0f, from, 0f, until, intArrayOf(base, dark, dark, base), floatArrayOf(0f, soft, 1 - soft, 1f), Shader.TileMode.CLAMP) })
    }

    /** Two footprints, one ahead of the other. */
    private fun foot(canvas: Canvas, x: Float, y: Float, p: Paint) {
        for ((dx, dy) in listOf(5f to 4f, 18f to -4f)) {
            canvas.drawOval(x + dx - 4, y + dy - 10, x + dx + 5, y + dy + 3, p)
            canvas.drawOval(x + dx - 3, y + dy + 5, x + dx + 4, y + dy + 11, p)
        }
    }

    private fun glyph(text: String, width: Int, height: Int, size: Float, ink: Int, align: Paint.Align = Paint.Align.CENTER): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = size; color = ink; textAlign = align; fontFeatureSettings = "tnum" }
        while (p.measureText(text) > width) p.textSize -= 1
        val x = when (align) { Paint.Align.LEFT -> 0f; Paint.Align.RIGHT -> width.toFloat(); else -> width / 2f }
        // Digits set the height for all, so everything on a line stands on the same line.
        val box = Rect().also { p.getTextBounds("0", 0, 1, it) }
        Canvas(b).drawText(text, x, (height - box.height()) / 2f - box.top, p)
        return b
    }

    private inner class Glyphs(ink: Int) {
        val clock = (0..9).map { glyph("$it", PhotoStyle.DIGIT, PhotoStyle.CLOCK_H, 124f, ink) } + glyph(":", PhotoStyle.COLON, PhotoStyle.CLOCK_H, 100f, ink)
        val week = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").map { glyph(it, PhotoStyle.WEEK, PhotoStyle.DATE_H, 34f, ink, Paint.Align.RIGHT) }
        val day = (0..9).map { glyph("$it", PhotoStyle.DAY, PhotoStyle.DATE_H, 34f, ink) }
        val month = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec").map { glyph(it, PhotoStyle.MONTH, PhotoStyle.DATE_H, 34f, ink, Paint.Align.LEFT) }
        val facts = (0..9).map { glyph("$it", PhotoStyle.FACT, PhotoStyle.FACT_H, 28f, ink) }
    }
    private val made = HashMap<Int, Glyphs>()
    private fun glyphs(ink: PhotoStyle.Ink) = synchronized(made) { made.getOrPut(ink.argb) { Glyphs(ink.argb) } }

    /** The whole face with example values. */
    fun preview(canvas: Canvas, crop: Crop, style: PhotoStyle) {
        background(canvas, crop, style)
        val g = glyphs(style.ink)
        fun run(x: Int, y: Int, all: List<Bitmap>) { var at = x.toFloat(); for (b in all) { canvas.drawBitmap(b, at, y.toFloat(), null); at += b.width } }
        fun digits(from: List<Bitmap>, text: String) = text.map { from[if (it == ':') 10 else it - '0'] }
        run(PhotoStyle.CLOCK_X, style.clockY, digits(g.clock, "10:08"))
        if (style.date) {
            val today = LocalDate.now()
            run(PhotoStyle.WEEK_X, style.dateY, listOf(g.week[today.dayOfWeek.value - 1]))
            run(PhotoStyle.DAY_X, style.dateY, digits(g.day, "%02d".format(java.util.Locale.ROOT, today.dayOfMonth)))
            run(PhotoStyle.MONTH_X, style.dateY, listOf(g.month[today.monthValue - 1]))
        }
        if (style.steps) run(style.stepsX + PhotoStyle.ICON, style.factsY, digits(g.facts, "6240"))
        if (style.battery) run(style.batteryX + PhotoStyle.ICON, style.factsY, digits(g.facts, "85"))
    }

    /** Takes a moment, so not on the main thread. */
    fun file(crop: Crop, style: PhotoStyle): ByteArray {
        fun picture(b: Bitmap, alpha: Boolean) = Picture(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }, alpha)
        fun drawn(draw: (Canvas) -> Unit) = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
        val g = glyphs(style.ink)
        fun all(b: List<Bitmap>) = b.map { picture(it, true) }
        return FaceMaker.photo(style, picture(drawn { background(it, crop, style) }, false), picture(Bitmap.createScaledBitmap(drawn { preview(it, crop, style) }, 214, 246, true), false),
            all(g.clock), all(g.week), all(g.day), all(g.month), all(g.facts))
    }

    companion object {
        private const val ENOUGH = 1400

        /** Null when it is not a picture Android can open. Large photos are read smaller. */
        fun load(from: ContentResolver, uri: Uri): Bitmap? = try {
            if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(from, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val k = ENOUGH / minOf(info.size.width, info.size.height).toFloat()
                if (k < 1) decoder.setTargetSize(maxOf(1, (info.size.width * k).toInt()), maxOf(1, (info.size.height * k).toInt()))
            } else {
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                from.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
                from.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(size.outWidth, size.outHeight) / ENOUGH) }) }
            }
        } catch (_: java.io.IOException) { null } catch (_: SecurityException) { null } catch (_: RuntimeException) { null }
    }
}
