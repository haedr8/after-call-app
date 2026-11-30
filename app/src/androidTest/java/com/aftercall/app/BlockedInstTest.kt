package com.aftercall.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// الحظر لازم يمسك الرقم مهما تغيّرت صيغته، لأن المكالمة قد تصل بصيغة
// محلية أو دولية أو فيها مسافات.
@RunWith(AndroidJUnit4::class)
class BlockedInstTest {

    private val ctx: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun clean() {
        ctx.getSharedPreferences("blocked", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun oneNumberBlocksAllItsForms() {
        Blocked.add(ctx, "07700155712", "مزعج")
        for (form in listOf(
            "07700155712",
            "+9647700155712",
            "009647700155712",
            "7700155712",
            "0770 015 5712",
            "0770-015-5712",
            "٠٧٧٠٠١٥٥٧١٢"
        )) {
            assertTrue("ما حظر الصيغة: $form", Blocked.isBlocked(ctx, form))
        }
    }

    @Test
    fun otherNumbersStayFree() {
        Blocked.add(ctx, "07700155712", "")
        for (ok in listOf("07700155713", "07801234567", "+9647512345678")) {
            assertFalse("حظر رقماً غير محظور: $ok", Blocked.isBlocked(ctx, ok))
        }
    }

    @Test
    fun removingReallyUnblocks() {
        Blocked.add(ctx, "07700155712", "مزعج")
        assertTrue(Blocked.isBlocked(ctx, "07700155712"))
        Blocked.remove(ctx, "+9647700155712") // بصيغة مختلفة عن صيغة الإضافة
        assertFalse(Blocked.isBlocked(ctx, "07700155712"))
        assertEquals(0, Blocked.count(ctx))
    }

    @Test
    fun theListShowsWhatWasAddedNewestFirst() {
        Blocked.add(ctx, "07700000001", "واحد")
        Thread.sleep(5)
        Blocked.add(ctx, "07700000002", "اثنان")
        val all = Blocked.all(ctx)
        assertEquals(2, all.size)
        assertTrue("الأحدث يجب أن يكون أولاً", all[0].number.endsWith("2"))
        assertEquals("اثنان", all[0].reason)
        assertTrue(all[0].at > 0)
    }

    @Test
    fun hiddenNumbersFollowTheSwitchOnly() {
        // رقم مخفي = لا رقم أصلاً
        assertFalse(Blocked.isBlocked(ctx, ""))
        Blocked.setHideUnknown(ctx, true)
        assertTrue(Blocked.isBlocked(ctx, ""))
        // والمفتاح يجب ألا يظهر كأنه رقم محظور بالقائمة
        assertEquals(0, Blocked.count(ctx))
        Blocked.setHideUnknown(ctx, false)
        assertFalse(Blocked.isBlocked(ctx, ""))
    }

    @Test
    fun theSwitchDoesNotBlockRealNumbers() {
        Blocked.setHideUnknown(ctx, true)
        assertFalse(Blocked.isBlocked(ctx, "07700155799"))
    }
}
