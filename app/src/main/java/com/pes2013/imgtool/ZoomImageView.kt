package com.pes2013.imgtool

import android.content.Context
import android.graphics.Matrix
import android.graphics.PointF
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import kotlin.math.max
import kotlin.math.min

class ZoomImageView(context: Context) : ImageView(context) {

    private val matrixValue = Matrix()
    private val startPoint = PointF()
    private var scale = 1f
    private var initialized = false

    private val detector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val next = (scale * detector.scaleFactor).coerceIn(0.5f, 8f)
                val factor = next / scale
                matrixValue.postScale(
                    factor, factor,
                    detector.focusX, detector.focusY
                )
                scale = next
                imageMatrix = matrixValue
                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
        setBackgroundColor(0xFF181818.toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val drawable = drawable ?: return
        val fit = min(
            w.toFloat() / drawable.intrinsicWidth,
            h.toFloat() / drawable.intrinsicHeight
        )
        scale = fit
        matrixValue.reset()
        matrixValue.setScale(fit, fit)
        matrixValue.postTranslate(
            (w - drawable.intrinsicWidth * fit) / 2,
            (h - drawable.intrinsicHeight * fit) / 2
        )
        imageMatrix = matrixValue
        initialized = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        detector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startPoint.set(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!detector.isInProgress) {
                    val dx = event.x - startPoint.x
                    val dy = event.y - startPoint.y
                    matrixValue.postTranslate(dx, dy)
                    imageMatrix = matrixValue
                    startPoint.set(event.x, event.y)
                }
                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }
}
