package com.ziaee.zabankhan.ui

import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class SidePanelHostTest {
    @Test
    fun onlyCurrentOwnerCanClearSlot() {
        val host = SidePanelHost()
        val first = Any()
        val second = Any()
        host.show(first, dismiss = {}) {}
        host.show(second, dismiss = {}) {}

        host.clear(first)
        assertSame(second, host.slot?.owner)
        host.clear(second)
        assertNull(host.slot)
    }
}
