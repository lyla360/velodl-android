package com.velodl.app

import com.velodl.app.engine.AppUpdater
import com.velodl.app.ui.components.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun newerPatch_isGreater() {
        assertEquals(1, AppUpdater.compareVersionNames("3.7.0", "3.6.1"))
    }

    @Test
    fun older_isLess() {
        assertEquals(-1, AppUpdater.compareVersionNames("3.6.1", "3.7.0"))
    }

    @Test
    fun equalWithPadding_isZero() {
        assertEquals(0, AppUpdater.compareVersionNames("3.7", "3.7.0"))
        assertEquals(0, AppUpdater.compareVersionNames("3.7.0", "3.7.0"))
    }

    @Test
    fun suffixIsIgnored() {
        assertEquals(0, AppUpdater.compareVersionNames("3.7.0-beta", "3.7.0"))
        assertEquals(1, AppUpdater.compareVersionNames("4.0.0", "3.9.9"))
    }
}

class FormatBytesTest {

    @Test
    fun zeroOrNegative_isUnknown() {
        assertEquals("حجم غير معروف", formatBytes(0L))
        assertEquals("حجم غير معروف", formatBytes(-5L))
    }

    @Test
    fun kilobytes() {
        assertEquals("2 KB", formatBytes(2 * 1024L))
    }

    @Test
    fun megabytes() {
        assertEquals("1.5 MB", formatBytes(1_572_864L))
    }

    @Test
    fun gigabytes() {
        assertEquals("1.00 GB", formatBytes(1_073_741_824L))
    }
}
