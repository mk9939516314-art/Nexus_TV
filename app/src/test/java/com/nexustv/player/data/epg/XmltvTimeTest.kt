package com.nexustv.player.data.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XmltvTimeTest {
    @Test fun parsesOffsetTimes() {
        // 2026-12-03 08:00 IST == 02:30 UTC
        assertEquals(1796265000000L, XmltvTime.parse("20261203080000 +0530"))
    }

    @Test fun missingOffsetIsUtc() {
        assertEquals(1796265000000L, XmltvTime.parse("20261203023000"))
    }

    @Test fun garbageReturnsNull() {
        assertNull(XmltvTime.parse("tomorrow"))
        assertNull(XmltvTime.parse(null))
    }
}
