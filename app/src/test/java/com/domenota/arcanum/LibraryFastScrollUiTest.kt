package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
@OptIn(ExperimentalFoundationApi::class)
class LibraryFastScrollUiTest{
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Test fun gridMovesBeforeFingerRelease(){
        val grid=LazyGridState()
        var commits=0
        compose.setContent{MaterialTheme{
            Row(Modifier.width(300.dp).height(300.dp)){
                LazyVerticalGrid(GridCells.Fixed(2),Modifier.weight(1f).fillMaxHeight(),state=grid){
                    items(200){Text("$it",Modifier.height(64.dp))}
                }
                GalleryFastScrollLane(200,0,false,true,labelFor={null},
                    onCommit={commits++;grid.requestScrollToItem(it)},onDragRank={grid.requestScrollToItem(it)})
            }
        }}
        val lane=compose.onNodeWithContentDescription("Быстрая прокрутка")
        lane.performTouchInput{down(Offset(center.x,height*.35f))}
        compose.runOnIdle{assertTrue(grid.firstVisibleItemIndex>=60);assertEquals(0,commits)}
        lane.performTouchInput{moveTo(Offset(center.x,height*.70f))}
        compose.runOnIdle{assertTrue(grid.firstVisibleItemIndex>=130);assertEquals(0,commits)}
        lane.performTouchInput{up()}
        compose.runOnIdle{assertEquals(1,commits);assertTrue(grid.firstVisibleItemIndex>=130)}
    }
    @Test fun cursorGalleryStillCommitsOnlyOnRelease(){
        val commits=mutableListOf<Int>()
        compose.setContent{MaterialTheme{
            GalleryFastScrollLane(100,0,false,true,Modifier.height(200.dp),labelFor={null},onCommit={commits.add(it)})
        }}
        val lane=compose.onNodeWithContentDescription("Быстрая прокрутка")
        lane.performTouchInput{down(Offset(center.x,height*.25f));moveTo(Offset(center.x,height*.75f))}
        compose.runOnIdle{assertTrue(commits.isEmpty())}
        lane.performTouchInput{up()}
        compose.runOnIdle{assertEquals(1,commits.size);assertTrue(commits.single() in 73..76)}
    }
}
