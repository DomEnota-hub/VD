package com.domenota.arcanum

import android.content.Context

/** Persist presentation-only flags; searches, rows and private IDs remain process-local. */
internal class DirectoryDisplayPreferences(context:Context){
    private val prefs=context.applicationContext.getSharedPreferences("directory_display",Context.MODE_PRIVATE)
    fun grid(kind:String):Boolean{
        require(kind=="PERSON" || kind=="COLLECTION")
        return prefs.getBoolean("grid_$kind",kind=="COLLECTION")
    }
    fun setGrid(kind:String,value:Boolean){
        require(kind=="PERSON" || kind=="COLLECTION")
        prefs.edit().putBoolean("grid_$kind",value).apply()
    }
}
