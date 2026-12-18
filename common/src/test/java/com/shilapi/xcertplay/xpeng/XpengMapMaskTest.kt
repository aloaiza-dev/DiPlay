package com.shilapi.xcertplay.xpeng

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XpengMapMaskTest {
    @Test fun cardMaskMatchesTheOemSoftEdgesOnAllFourSides() {
        val app = RuntimeEnvironment.getApplication()
        val root = XpengMapMask(app)
        root.addView(View(app).apply { setBackgroundColor(Color.GREEN) },
            FrameLayout.LayoutParams(-1, -1))
        root.measure(View.MeasureSpec.makeMeasureSpec(XpengMapMask.WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(XpengMapMask.HEIGHT, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, XpengMapMask.WIDTH, XpengMapMask.HEIGHT)
        val bitmap = Bitmap.createBitmap(XpengMapMask.WIDTH, XpengMapMask.HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            root.draw(Canvas(bitmap))
            fun alpha(x: Int, y: Int) = Color.alpha(bitmap.getPixel(x, y))
            // Values from cp_navi_bg_mask_normal (520x580): soft left/right/top/bottom edges and corners.
            assertEquals(255, alpha(260, 290))
            assertEquals(27, alpha(0, 290))
            assertEquals(113, alpha(10, 290))
            assertEquals(25, alpha(519, 290))
            assertEquals(0, alpha(260, 0))
            assertEquals(123, alpha(260, 10))
            assertEquals(255, alpha(260, 20))
            assertEquals(19, alpha(260, 579))
            assertEquals(0, alpha(0, 0))
            assertEquals(0, alpha(519, 0))
            assertEquals(Color.GREEN, bitmap.getPixel(260, 290))
        } finally {
            bitmap.recycle()
        }
    }
}
