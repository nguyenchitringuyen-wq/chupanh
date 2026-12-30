package com.congtrinh.photo

import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

object WatermarkHelper {
    enum class Position {
        BOTTOM_LEFT, BOTTOM_RIGHT, TOP_LEFT, TOP_RIGHT
    }

    fun applyWatermark(
        sourceFile: File,
        projectName: String,
        coordMode: String, // "VN2000", "WGS84", "BOTH"
        lat: Double?,
        lon: Double?,
        kttDeg: Double,
        mui: Int,
        customNote: String,
        position: Position = Position.BOTTOM_LEFT
    ) {
        val original = BitmapFactory.decodeFile(sourceFile.absolutePath) ?: return
        val exif = ExifInterface(sourceFile.absolutePath)
        val matrix = Matrix()
        if (exif.isFlipped) matrix.postScale(-1f, 1f)
        matrix.postRotate(exif.rotationDegrees.toFloat())
        val rotated = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
        if (rotated !== original) original.recycle()
        val mutable = rotated.copy(Bitmap.Config.ARGB_8888, true)
        if (rotated !== mutable) rotated.recycle()
        val canvas = Canvas(mutable)

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val lines = mutableListOf<String>()
        lines.add("$projectName | $dateStr")

        if (lat != null && lon != null) {
            val vn = Vn2000Converter.wgs84ToVn2000(lat, lon, kttDeg, mui)
            when (coordMode) {
                "VN2000" -> lines.add(String.format(Locale.US, "VN-2000 (KTT %s, %d°): X=%.1f, Y=%.1f", vn.ktt, vn.mui, vn.x, vn.y))
                "WGS84" -> lines.add(String.format(Locale.US, "WGS84: %.6f, %.6f", lat, lon))
                else -> {
                    lines.add(String.format(Locale.US, "VN-2000 (%s, %d°): X=%.1f, Y=%.1f", vn.ktt, vn.mui, vn.x, vn.y))
                    lines.add(String.format(Locale.US, "WGS84: %.6f, %.6f", lat, lon))
                }
            }
        }
        if (customNote.isNotBlank()) {
            lines.add("Ghi chú: $customNote")
        }

        var textSize = maxOf(28f, mutable.width / 32f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
        }
        val bgPaint = Paint().apply {
            color = Color.argb(140, 0, 0, 0)
        }

        val widest = lines.maxOf { textPaint.measureText(it) }
        val limit = mutable.width * 0.9f
        if (widest > limit) {
            textSize *= limit / widest
            textPaint.textSize = textSize
        }
        val padding = textSize * 0.6f
        val lineHeight = textSize * 1.3f
        val maxLineWidth = lines.maxOf { textPaint.measureText(it) }
        val boxWidth = maxLineWidth + padding * 2
        val boxHeight = lines.size * lineHeight + padding * 1.5f

        val startX = when (position) {
            Position.BOTTOM_LEFT, Position.TOP_LEFT -> padding
            Position.BOTTOM_RIGHT, Position.TOP_RIGHT -> mutable.width - boxWidth - padding
        }
        val startY = when (position) {
            Position.TOP_LEFT, Position.TOP_RIGHT -> padding
            Position.BOTTOM_LEFT, Position.BOTTOM_RIGHT -> mutable.height - boxHeight - padding
        }

        canvas.drawRoundRect(
            RectF(startX, startY, startX + boxWidth, startY + boxHeight),
            12f, 12f, bgPaint
        )

        lines.forEachIndexed { idx, line ->
            canvas.drawText(
                line,
                startX + padding,
                startY + padding + textSize * 0.85f + idx * lineHeight,
                textPaint
            )
        }

        val temp = File(sourceFile.parentFile, sourceFile.name + ".tmp")
        FileOutputStream(temp).use { out ->
            check(mutable.compress(Bitmap.CompressFormat.JPEG, 92, out))
        }
        mutable.recycle()
        val newExif = ExifInterface(temp.absolutePath)
        newExif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date()))
        if (lat != null && lon != null) newExif.setLatLong(lat, lon)
        newExif.saveAttributes()
        check(temp.renameTo(sourceFile))
    }
}
