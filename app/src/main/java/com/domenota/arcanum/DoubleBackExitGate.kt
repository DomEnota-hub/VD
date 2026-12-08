package com.domenota.arcanum

/** Monotonic, session-local exit confirmation; never saved across recreation. */
internal class DoubleBackExitGate {
    private var first:Long?=null
    fun reset(){first=null}
    fun press(now:Long):Boolean{
        val prior=first
        if(prior!=null && now>=prior && now-prior<=3000L){reset();return true}
        first=now
        return false
    }
}
