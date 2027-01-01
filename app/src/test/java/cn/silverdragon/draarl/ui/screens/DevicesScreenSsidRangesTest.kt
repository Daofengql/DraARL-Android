package cn.silverdragon.draarl.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicesScreenSsidRangesTest {
    @Test
    fun collapsesConsecutiveSsidsAndDeduplicates() {
        assertEquals("", formatSsidRanges(emptyList()))
        assertEquals("7", formatSsidRanges(listOf(7)))
        assertEquals("7、8", formatSsidRanges(listOf(8, 7)))
        assertEquals("13–99、106–254", formatSsidRanges((13..99).toList() + (106..254).toList() + listOf(13)))
        assertEquals("1、3–5、7、8、10–12", formatSsidRanges(listOf(1, 3, 4, 5, 7, 8, 10, 11, 12)))
    }
}
