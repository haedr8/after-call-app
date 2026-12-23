package com.aftercall.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimsTest {
    private fun sim(id: String, sub: Int, slot: Int, name: String = "") = Sims.Sim(null, id, sub, slot, name)

    @Test
    fun slotsAreUniqueAndKeepKnownOnes() {
        assertEquals(listOf(1, 2), Sims.assignSlots(listOf(1, 2)))
        assertEquals(listOf(2, 1), Sims.assignSlots(listOf(2, 1)))
        assertEquals(listOf(1, 2), Sims.assignSlots(listOf(0, 0)))
        assertEquals(listOf(1, 2), Sims.assignSlots(listOf(0, 2)))
        assertEquals(listOf(1, 2), Sims.assignSlots(listOf(1, 1)))
    }

    @Test
    fun findByAccountIdThenBySubscription() {
        val l = listOf(sim("acc-a", 1, 1), sim("acc-b", 5, 2))
        assertEquals(2, Sims.find(l, "acc-b")?.slot)
        assertEquals(2, Sims.find(l, "5")?.slot)
        assertNull(Sims.find(l, ""))
        assertNull(Sims.find(l, null))
        assertNull(Sims.find(l, "removed-sim"))
        assertNull(Sims.find(listOf(sim("x", -1, 1)), "-1"))
    }

    @Test
    fun exactAccountIdWinsOverSubscriptionNumber() {
        val l = listOf(sim("2", 1, 1), sim("1", 2, 2))
        assertEquals(2, Sims.find(l, "1")?.slot)
    }

    @Test
    fun namesAndColors() {
        assertEquals("شريحة 1", sim("a", 1, 1).full)
        assertEquals("شريحة 2 (زين)", sim("a", 1, 2, "زين").full)
        assertNotEquals(Sims.colorOf(1), Sims.colorOf(2))
    }
}
