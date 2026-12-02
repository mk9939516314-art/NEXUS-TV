package com.nexustv.player

import com.nexustv.player.data.parser.XmltvTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XmltvTimeTest {
    @Test fun parsesUtc() = assertEquals(1_704_067_200_000L, XmltvTime.parse("20240101000000 +0000"))
    @Test fun appliesOffset() = assertEquals(1_704_067_200_000L - 3_600_000L, XmltvTime.parse("20240101000000 +0100"))
    @Test fun missingOffsetDefaultsToUtc() = assertEquals(1_704_067_200_000L, XmltvTime.parse("20240101000000"))
    @Test fun garbageIsNull() {
        assertNull(XmltvTime.parse("nope"))
        assertNull(XmltvTime.parse(null))
        assertNull(XmltvTime.parse("20241301000000 +0000"))
    }
}
