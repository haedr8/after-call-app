package com.aftercall.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PrettyTest {
    @Test fun local() = assertEquals("0770 123 4567", Store.pretty("07701234567"))
    @Test fun international() = assertEquals("0780 493 3816", Store.pretty("+9647804933816"))
    @Test fun doubleZero() = assertEquals("0780 493 3816", Store.pretty("009647804933816"))
    @Test fun noZero() = assertEquals("0770 123 4567", Store.pretty("7701234567"))
    @Test fun foreignUnchanged() = assertEquals("+442079460958", Store.pretty("+442079460958"))
}
