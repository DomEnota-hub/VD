package com.domenota.arcanum

internal data class MoveProgress(val batchId:String,val label:String,val done:Int,val total:Int,val awaitingConsent:Boolean=false)
