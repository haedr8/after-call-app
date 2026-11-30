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

// الوضع الداكن على أندرويد حقيقي: الاختيار اليدوي يجب أن يطيع فوراً،
// والألوان يجب أن تنقلب فعلاً لا أن تبقى كما هي.
@RunWith(AndroidJUnit4::class)
class NightInstTest {

    private val ctx: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun clean() {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        Night.invalidate()
    }

    @Test
    fun theDefaultIsAutomatic() {
        assertEquals(Night.AUTO, Night.mode(ctx))
    }

    @Test
    fun manualChoiceObeysImmediately() {
        Night.setMode(ctx, Night.DARK)
        assertTrue("اختار داكن ولم يصر داكناً", Night.isDark(ctx))
        Night.setMode(ctx, Night.LIGHT)
        assertFalse("اختار فاتح وبقي داكناً", Night.isDark(ctx))
    }

    @Test
    fun theColoursActuallyFlip() {
        Night.setMode(ctx, Night.LIGHT)
        T.sync(ctx)
        val lightBg = T.BG
        val lightInk = T.INK
        assertFalse(T.dark)

        Night.setMode(ctx, Night.DARK)
        T.sync(ctx)
        assertTrue(T.dark)
        assertTrue("الخلفية ما تغيّرت", T.BG != lightBg)
        assertTrue("لون النص ما تغيّر", T.INK != lightInk)

        // النص لازم يكون أفتح من الخلفية في الوضع الداكن، وإلا لا يُقرأ
        assertTrue("النص ليس أفتح من الخلفية", lum(T.INK) > lum(T.BG) + 60)
        assertTrue("البطاقة ليست قريبة من الخلفية", Math.abs(lum(T.WHITE) - lum(T.BG)) < 60)

        Night.setMode(ctx, Night.LIGHT)
        T.sync(ctx)
        assertTrue("النص ليس أغمق من الخلفية بالوضع الفاتح", lum(T.INK) < lum(T.BG) - 60)
    }

    private fun lum(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    @Test
    fun theDescriptionSaysSomethingUseful() {
        Night.setMode(ctx, Night.DARK)
        assertEquals(Night.label(Night.DARK), Night.describe(ctx))
        Night.setMode(ctx, Night.AUTO)
        assertTrue("الوصف فارغ", Night.describe(ctx).isNotEmpty())
    }

    @Test
    fun everyModeHasAnArabicLabel() {
        for (m in listOf(Night.AUTO, Night.LIGHT, Night.DARK, Night.SYSTEM)) {
            val l = Night.label(m)
            assertTrue("ما كو تسمية للوضع $m", l.isNotEmpty())
            assertTrue("التسمية ليست عربية: $l", l.any { it in '؀'..'ۿ' })
        }
    }
}
