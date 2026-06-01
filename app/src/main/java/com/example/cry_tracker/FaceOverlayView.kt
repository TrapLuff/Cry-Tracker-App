package com.example.cry_tracker

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View

class FaceOverlayView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private val paint = Paint().apply {
        color = Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val headPaint = Paint().apply {
        color = Color.CYAN
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private var faceRects = mutableListOf<Rect>()
    private var faces = mutableListOf<FaceDisplayData>()

    private val textPaint = Paint().apply {
        color = Color.WHITE
        textSize = 40f
    }

    // 👇 размеры камеры
    var imageWidth = 1
    var imageHeight = 1
    var isFrontCamera = true

    var rotationDegrees = 0

    fun setFaces(
        faceList: List<FaceDisplayData>,
        imgW: Int,
        imgH: Int,
        front: Boolean,
        rotation: Int
    ) {
        faces.clear()
        faces.addAll(faceList)

        imageWidth = imgW
        imageHeight = imgH
        isFrontCamera = front
        rotationDegrees = rotation

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        for (face in faces) {

            val rect = face.rect
            val isLandscape = rotationDegrees == 90 || rotationDegrees == 270

            val scaleX = if (isLandscape) {
                width.toFloat() / imageHeight
            } else {
                width.toFloat() / imageWidth
            }

            val scaleY = if (isLandscape) {
                height.toFloat() / imageWidth
            } else {
                height.toFloat() / imageHeight
            }

            var left = rect.left * scaleX
            var top = rect.top * scaleY
            var right = rect.right * scaleX
            var bottom = rect.bottom * scaleY

            // зеркалим для фронтальной камеры
            if (isFrontCamera) {
                val tempLeft = left
                left = width - right
                right = width - tempLeft
            }

            // ЛИЦО (как есть)
            canvas.drawRect(left, top, right, bottom, paint)

            //  "ГОЛОВА" (расширяем bbox)

            val paddingX = (right - left) * 0.02f
            val paddingY = (bottom - top) * 0.5f

            val headLeft = left - paddingX
            val headRight = right + paddingX
            val headTop = top - paddingY * 1.3f
            val headBottom = bottom + paddingY

            if (!isLandscape)
            {canvas.drawRect(headLeft, headTop, headRight, headBottom, headPaint)}

            val state = when {
                face.cryScore > 0.95f -> "Рыдание 😭"
                face.cryScore > 0.75f -> "Плач \uD83D\uDE22"
                face.cryScore > 0.5f -> "Легкая грусть 😟"
                else -> "Стандарт 🙂"
            }

            canvas.drawText(
                "ID ${face.id}",
                left,
                top - 60,
                textPaint
            )

            canvas.drawText(
                "${"%.2f".format(face.cryScore)} $state",
                left,
                top - 20,
                textPaint
            )
        }
    }
}