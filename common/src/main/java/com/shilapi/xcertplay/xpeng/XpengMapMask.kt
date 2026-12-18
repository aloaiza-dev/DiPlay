package com.shilapi.xcertplay.xpeng

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.widget.FrameLayout

/**
 * The XPeng instrument app's own 520x580 CarPlay card mask (`cp_navi_bg_mask_normal`).
 * The OEM applies this bitmap to the alter-frame screenshot with DST_IN before CpMiniMapView
 * shows it: soft edges on all four sides, rounded corners, and no day/night color.
 * Here the same alpha profile is applied to the decoded video.
 */
internal class XpengMapMask(context: android.content.Context) : FrameLayout(context) {
    private val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    override fun dispatchDraw(canvas: Canvas) {
        // One isolated GPU layer: DST_IN must affect the map, never the instrument underneath.
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.dispatchDraw(canvas)
        canvas.drawBitmap(CARD_MASK, 0f, 0f, mask)
        canvas.restoreToCount(layer)
    }

    companion object {
        const val WIDTH = 520
        const val HEIGHT = 580

        // Alpha profiles read from the cp_navi_bg_mask_normal asset. Not checked on the car yet.
        // DST_OUT/MaskFullView is not used: the OEM card mask has its own soft edges and rounded corners.
        private val LEFT_EDGE = intArrayOf(
            27, 32, 39, 47, 55, 64, 73, 82, 93, 103, 113, 123, 133, 144, 154, 164,
            174, 183, 192, 201, 209, 216, 223, 229, 234, 239, 243, 246, 248, 250, 251, 252,
            253, 254, 254,
        )
        private val RIGHT_EDGE = intArrayOf(
            254, 254, 253, 253, 251, 250, 248, 246, 243, 239, 234, 230, 224, 217, 211, 203,
            195, 187, 178, 169, 159, 150, 141, 131, 121, 112, 102, 93, 84, 75, 67, 58,
            50, 43, 36, 30, 25,
        )
        private val TOP_EDGE = intArrayOf(
            0, 0, 0, 0, 0, 56, 69, 83, 97, 110, 123, 136, 149, 163, 176, 189,
            202, 215, 229, 242,
        )
        private val BOTTOM_EDGE = intArrayOf(
            254, 253, 253, 252, 223, 192, 161, 131, 101, 72, 44, 19,
        )

        private val CARD_MASK: Bitmap by lazy { buildMask() }

        private fun buildMask(): Bitmap {
            val horizontal = IntArray(WIDTH) { x ->
                when {
                    x < LEFT_EDGE.size -> LEFT_EDGE[x]
                    x >= WIDTH - RIGHT_EDGE.size -> RIGHT_EDGE[x - (WIDTH - RIGHT_EDGE.size)]
                    else -> 255
                }
            }
            val vertical = IntArray(HEIGHT) { y ->
                when {
                    y < TOP_EDGE.size -> TOP_EDGE[y]
                    y >= HEIGHT - BOTTOM_EDGE.size -> BOTTOM_EDGE[y - (HEIGHT - BOTTOM_EDGE.size)]
                    else -> 255
                }
            }
            val pixels = IntArray(WIDTH * HEIGHT)
            for (y in 0 until HEIGHT) {
                val vy = vertical[y]
                val row = y * WIDTH
                for (x in 0 until WIDTH) {
                    val alpha = (horizontal[x] * vy + 127) / 255
                    pixels[row + x] = (alpha shl 24) or 0x00FFFFFF
                }
            }
            return Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        }
    }
}
