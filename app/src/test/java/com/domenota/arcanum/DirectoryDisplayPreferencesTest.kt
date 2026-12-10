package com.domenota.arcanum

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class DirectoryDisplayPreferencesTest{
    @Test fun gridChoicesSurviveNewPreferenceOwnerAndAreIndependent(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val store=context.getSharedPreferences("directory_display",Context.MODE_PRIVATE)
        store.edit().clear().commit()
        try{
            val initial=DirectoryDisplayPreferences(context)
            assertFalse(initial.grid("PERSON"))
            assertTrue(initial.grid("COLLECTION"))
            initial.setGrid("PERSON",true)
            initial.setGrid("COLLECTION",false)
            val reopened=DirectoryDisplayPreferences(context)
            assertTrue(reopened.grid("PERSON"))
            assertFalse(reopened.grid("COLLECTION"))
            reopened.setGrid("PERSON",false)
            assertFalse(DirectoryDisplayPreferences(context).grid("PERSON"))
            assertFalse(DirectoryDisplayPreferences(context).grid("COLLECTION"))
        }finally{store.edit().clear().commit()}
    }
}
