package pl.hauser.dzienniczek.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PumpInputTest {
    @Test
    fun parsesCommaAndDot() {
        assertEquals(0.32, PumpInput.parseDecimal("0,32")!!, 1e-9)
        assertEquals(0.32, PumpInput.parseDecimal(" 0.32 ")!!, 1e-9)
        assertEquals(0.32, PumpInput.parseDecimal(",32")!!, 1e-9)
        assertNull(PumpInput.parseDecimal(""))
        assertNull(PumpInput.parseDecimal("abc"))
    }

    @Test
    fun rateRoundedToPumpStep() {
        val r = PumpInput.checkRate("0,325")
        assertEquals(FieldCheck.Ok(0.33), r)
    }

    @Test
    fun rateOutOfRangeIsError() {
        assertTrue(PumpInput.checkRate("3,2") is FieldCheck.Error)
        assertTrue(PumpInput.checkRate("0") is FieldCheck.Error)
    }

    @Test
    fun extraDoseZeroAllowed() {
        assertEquals(FieldCheck.Ok(0.0), PumpInput.checkExtraDose("0"))
    }

    @Test
    fun orderWarning() {
        assertNull(PumpInput.orderWarning(0.28, 0.32, 0.36))
        assertNull(PumpInput.orderWarning(0.32, 0.32, 0.32))
        assertNotNull(PumpInput.orderWarning(0.36, 0.32, 0.28))
        assertNull(PumpInput.orderWarning(null, 0.32, 0.36))
    }

    @Test
    fun formatsWithComma() {
        assertEquals("0,32", PumpInput.format(0.32))
    }
}
