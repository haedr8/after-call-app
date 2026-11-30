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

// ذاكرة العنوان: لازم يرجع نفس العنوان مهما جاء الرقم بصيغة مختلفة،
// ولازم النص والموقع يكونان مستقلّين، لأن الزبون ممكن يكون عنده نص
// بلا موقع أو موقع بلا نص.
@RunWith(AndroidJUnit4::class)
class AddrInstTest {

    private val ctx: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun clean() {
        ctx.getSharedPreferences("notes", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun theAddressIsFoundWhateverTheNumberLooksLike() {
        Store.setNote(ctx, "07700155711", "بيت أبو علي، قرب الجامع")
        for (form in listOf("+9647700155711", "7700155711", "0770 015 5711", "07700155711")) {
            assertEquals(
                "ما لكى العنوان بصيغة: $form",
                "بيت أبو علي، قرب الجامع",
                Store.getAddr(ctx, form).text
            )
        }
    }

    @Test
    fun textAndLocationAreIndependent() {
        Store.setNote(ctx, "07700155711", "قرب المدرسة")
        var a = Store.getAddr(ctx, "07700155711")
        assertEquals("قرب المدرسة", a.text)
        assertFalse("ما المفروض يكون عنده موقع", a.hasLoc)

        Store.setAddrLoc(ctx, "07700155711", 33.3152, 44.3661)
        a = Store.getAddr(ctx, "07700155711")
        assertEquals("النص راح لمن انحفظ الموقع", "قرب المدرسة", a.text)
        assertTrue(a.hasLoc)
        assertEquals(33.3152, a.lat, 0.001)
        assertEquals(44.3661, a.lon, 0.001)
        assertTrue("ما انحفظ وقت", a.at > 0)
    }

    @Test
    fun aLocationAloneIsStillAnAddress() {
        Store.setAddrLoc(ctx, "07700155722", 30.5085, 47.7804)
        val a = Store.getAddr(ctx, "07700155722")
        assertEquals("", a.text)
        assertTrue(a.hasLoc)
        assertFalse("موقع بلا نص يجب أن يُعدّ عنواناً", a.isEmpty)
    }

    @Test
    fun deletingRemovesTextAndLocationTogether() {
        Store.setNote(ctx, "07700155711", "عنوان")
        Store.setAddrLoc(ctx, "07700155711", 33.3, 44.3)
        Store.clearAddr(ctx, "07700155711")
        val a = Store.getAddr(ctx, "07700155711")
        assertEquals("", a.text)
        assertFalse(a.hasLoc)
        assertTrue(a.isEmpty)
        assertEquals(0, Store.addrCount(ctx))
    }

    @Test
    fun theCountCountsCustomersNotFields() {
        Store.setNote(ctx, "07700000001", "واحد")
        Store.setAddrLoc(ctx, "07700000001", 33.0, 44.0) // نفس الزبون، حقول أكثر
        Store.setNote(ctx, "07700000002", "اثنان")
        assertEquals(2, Store.addrCount(ctx))
    }

    @Test
    fun anUnknownNumberHasNoAddress() {
        val a = Store.getAddr(ctx, "07709999999")
        assertTrue(a.isEmpty)
        assertEquals("", a.text)
        assertFalse(a.hasLoc)
    }
}
