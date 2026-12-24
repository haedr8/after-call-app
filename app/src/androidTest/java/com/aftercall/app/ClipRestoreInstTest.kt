package com.aftercall.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// الاستعادة القديمة من الحافظة كانت تحفظ الموقع كنص، فينهار التطبيق
// من يفتح رقم الزبون.
@RunWith(AndroidJUnit4::class)
class ClipRestoreInstTest {

    private val ctx: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun clean() {
        ctx.getSharedPreferences("notes", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun check() {
        val a = Store.getAddr(ctx, "07700155711")
        assertEquals("قرب المدرسة", a.text)
        assertEquals(33.3152, a.lat, 0.001)
        assertEquals(44.3661, a.lon, 0.001)
        assertTrue(a.at > 0)
    }

    @Test
    fun clipboardRoundTripKeepsLocation() {
        Store.setNote(ctx, "07700155711", "قرب المدرسة")
        Store.setAddrLoc(ctx, "07700155711", 33.3152, 44.3661)
        val text = Store.backup(ctx)
        clean()
        Store.restore(ctx, text)
        check()
    }

    @Test
    fun phonesAlreadyDamagedByOldRestoreStillOpen() {
        ctx.getSharedPreferences("notes", Context.MODE_PRIVATE).edit()
            .putString("700155711", "قرب المدرسة")
            .putString("700155711#lat", "33.3152").putString("700155711#lon", "44.3661")
            .putString("700155711#at", "1700000000000").commit()
        check()
    }

    @Test
    fun debtPhoneIsSavedAndOldDebtsStillRead() {
        val p = ctx.getSharedPreferences("budget", Context.MODE_PRIVATE)
        p.edit().putString("debts", "[{\"id\":5,\"w\":\"علي\",\"a\":9000,\"p\":1000,\"owe\":false,\"n\":\"\",\"t\":5}]").commit()
        val d = Budget.debts(ctx).single()
        assertEquals("", d.phone)
        assertTrue(Budget.remindText(d).contains("8,000"))
        Budget.replaceDebt(ctx, Debt(d.id, d.who, d.total, d.paid, d.owe, d.note, d.t, "07700155711"))
        val e = Budget.debts(ctx).single()
        assertEquals("07700155711", e.phone)
        assertEquals(8000L, e.left)
        p.edit().clear().commit()
    }
}
