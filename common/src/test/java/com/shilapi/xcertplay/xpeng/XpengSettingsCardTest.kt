package com.shilapi.xcertplay.xpeng

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.shilapi.xcertplay.DiPlayActivity
import com.shilapi.xcertplay.SettingsCategory
import com.shilapi.xcertplay.SettingsInformationArchitecture
import com.shilapi.xcertplay.SettingsSection
import com.shilapi.xcertplay.host.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class XpengSettingsCardTest {
    @Test fun theXpengCardIsInVehicleOnly() {
        val categories = SettingsInformationArchitecture.sectionsByCategory
            .filterValues { SettingsSection.XPENG in it }.keys
        assertEquals(setOf(SettingsCategory.VEHICLE), categories)
    }

    @Test fun theCardHoldsTheClusterGuidanceSwitch() {
        val activity = Robolectric.buildActivity(DiPlayActivity::class.java).get()
        activity.setTheme(android.R.style.Theme_Material_NoActionBar)
        try {
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            DiPlayActivity::class.java.getDeclaredMethod("xpengSettingsControls", LinearLayout::class.java)
                .apply { isAccessible = true }.invoke(activity, card)
            assertTrue(allViews(card).filterIsInstance<TextView>().any {
                it.text.toString() == activity.getString(R.string.settings_xpeng_cluster_guidance)
            })
        } finally {
            activity.finish()
        }
    }

    private fun allViews(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(allViews(view.getChildAt(i)))
    }
}
