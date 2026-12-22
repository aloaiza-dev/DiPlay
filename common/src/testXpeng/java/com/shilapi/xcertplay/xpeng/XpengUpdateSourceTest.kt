// SPDX-License-Identifier: AGPL-3.0-only
package com.shilapi.xcertplay.xpeng

import com.shilapi.xcertplay.update.UpdateClient
import org.junit.Assert.assertEquals
import org.junit.Test

class XpengUpdateSourceTest {
    @Test fun updatesComeFromTheForkThatPublishesThisVariant() {
        assertEquals("https://api.github.com/repos/aloaiza-dev/DiPlay/releases?per_page=3", UpdateClient.RELEASES_URL)
    }
}
