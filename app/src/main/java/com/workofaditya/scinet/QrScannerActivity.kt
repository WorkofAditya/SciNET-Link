package com.workofaditya.scinet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import kotlin.math.min

/**
 * Portrait-only scanner screen. The guide is an overlay; decoding still uses
 * the scanner's normal camera preview and barcode detection area.
 */
class QrScannerActivity : CaptureActivity() {
    override fun initializeContent(): DecoratedBarcodeView {
        val scanner = super.initializeContent()
        val content = findViewById<FrameLayout>(android.R.id.content)
        content.addView(
            QrFocusOverlay(this),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        return scanner
    }
}

private class QrFocusOverlay(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val side = min(280f * density, min(width, height) * 0.72f)
        val left = (width - side) / 2f
        val top = (height - side) / 2f
        val right = left + side
        val bottom = top + side
        val corner = 34f * density
        val path = Path().apply {
            moveTo(left, top + corner)
            lineTo(left, top)
            lineTo(left + corner, top)

            moveTo(right - corner, top)
            lineTo(right, top)
            lineTo(right, top + corner)

            moveTo(left, bottom - corner)
            lineTo(left, bottom)
            lineTo(left + corner, bottom)

            moveTo(right - corner, bottom)
            lineTo(right, bottom)
            lineTo(right, bottom - corner)
        }
        canvas.drawPath(path, paint)
    }
}
