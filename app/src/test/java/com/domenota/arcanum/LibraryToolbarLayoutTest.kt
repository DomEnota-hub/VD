package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class LibraryToolbarLayoutTest{
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Test fun fullBandTargetsCenterAndWrapWithoutOverlap(){
        var width by mutableStateOf(360.dp)
        val clicked=mutableListOf<String>()
        val labels=listOf("Тип","Дата","Фильтр","Сортировка","Выбор","Вид")
        compose.setContent{MaterialTheme{
            Column(Modifier.width(width)){
                LibraryToolbarLayout{
                    LibraryToolbarTap("Тип",onClick={clicked.add("Тип")}){Text("PDF")}
                    labels.drop(1).forEach{label->
                        LibraryToolbarIcon(Icons.Outlined.GridView,label){clicked.add(label)}
                    }
                }
            }
        }}
        fun bounds()=labels.map{label->compose.onNodeWithContentDescription(label)
            .assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsEqualTo(52.dp)
            .getUnclippedBoundsInRoot()}
        val wide=bounds()
        assertTrue(wide.all{it.top==wide.first().top})
        assertEquals(360f,(wide.last().right-wide.first().left).value,1f)
        wide.zipWithNext().forEach{(a,b)->assertEquals(a.right.value,b.left.value,1f)}
        compose.runOnIdle{width=300.dp}
        val narrow=bounds()
        assertTrue(narrow[1].top>=narrow[0].bottom)
        assertTrue(narrow.drop(1).all{it.top==narrow[1].top})
        for(label in labels)compose.onNodeWithContentDescription(label).performClick()
        compose.runOnIdle{assertEquals(labels,clicked)}
    }
}
