package com.aftercall.app

import org.junit.Assert.assertEquals
import org.junit.Test

class DtmfSeqTest {

    @Test
    fun cleanKeepsOnlyKeypadChars() {
        assertEquals("12*#0", DtmfSeq.clean("رقم الطلب: 1-2 *# 0!", false))
        assertEquals("4521", DtmfSeq.clean("٤٥٢١", false))
        assertEquals("4521", DtmfSeq.clean("۴۵۲۱", false))
        assertEquals("", DtmfSeq.clean("بدون أرقام", false))
    }

    @Test
    fun pausesOnlyWhenAllowedAndNeverDoubledOrAtEdges() {
        assertEquals("13", DtmfSeq.clean("1,3", false))
        assertEquals("1,3", DtmfSeq.clean(",1,,3,", true))
        assertEquals("1,3", DtmfSeq.clean("1،3", true))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val l = listOf(DtmfSeq.Saved("طلبات", "1,3"), DtmfSeq.Saved("الدعم", "2#"))
        assertEquals(l, DtmfSeq.decode(DtmfSeq.encode(l)))
    }

    @Test
    fun decodeSkipsBrokenLines() {
        assertEquals(emptyList<DtmfSeq.Saved>(), DtmfSeq.decode(null))
        assertEquals(emptyList<DtmfSeq.Saved>(), DtmfSeq.decode("no-tab\n\tonly-seq\nname\tabc"))
        assertEquals(listOf(DtmfSeq.Saved("a", "1")), DtmfSeq.decode("a\t1"))
    }

    @Test
    fun namesWithTabsOrNewlinesDoNotBreakStorage() {
        val l = listOf(DtmfSeq.Saved("a\tb\nc", "9"))
        assertEquals(listOf(DtmfSeq.Saved("a b c", "9")), DtmfSeq.decode(DtmfSeq.encode(l)))
    }

    @Test
    fun prettyShowsSteps() {
        assertEquals("1 ← 3", DtmfSeq.pretty("1,3"))
        assertEquals("12#", DtmfSeq.pretty("12#"))
    }
}
