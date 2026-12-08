package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test
class DoubleBackExitGateTest {
    @Test fun secondPressWithinThreeSecondsExitsAndConsumesWindow(){
        val gate=DoubleBackExitGate()
        assertFalse(gate.press(0));assertTrue(gate.press(3000));assertFalse(gate.press(3001))
        assertFalse(gate.press(6002));assertTrue(gate.press(6003))
    }
    @Test fun navigationAndPauseResetWindow(){
        val gate=DoubleBackExitGate()
        assertFalse(gate.press(100));gate.reset();assertFalse(gate.press(200));assertTrue(gate.press(201))
    }
}
