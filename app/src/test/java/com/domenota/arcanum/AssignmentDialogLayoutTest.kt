package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.database.DirectoryRow
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.PersonSourceEntity
import androidx.room.Room
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class AssignmentDialogLayoutTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun resultCountAndCreateRowDoNotMoveTitleSearchOrFooter()=assertStableResults(false)
    @Test fun compactSearchDoesNotJumpDuringDebounceOrCreate()=assertStableResults(true)

    @Test fun personSourcesListStaysAboveFooterAndCanOpenAddForm() {
        val db=Room.inMemoryDatabaseBuilder(compose.activity,CatalogDatabase::class.java).build()
        try {
            val rows=List(30){PersonSourceEntity("p","https://example.org/"+it,"Источник "+it)}
            compose.setContent {
                PersonSourcesDialog(db.personExtrasDao(),"p",rows,{true},{})
            }
            val list=compose.onNodeWithTag("person_sources_list").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val footer=compose.onNodeWithTag("assignment_footer").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(list.height>0f && list.bottom<=footer.top+1f)
            compose.onNodeWithText("Источник 0").assertIsDisplayed()
            compose.onNodeWithText("Добавить").performClick()
            compose.onNodeWithText("Добавить источник").assertIsDisplayed()
            compose.onNodeWithText("Адрес сайта").assertIsDisplayed()
            compose.onNodeWithText("Отмена").performClick()
            compose.onNodeWithTag("person_sources_list").assertIsDisplayed()
        } finally { db.close() }
    }


    @Test fun importFooterReceivesTouchAboveNavigationPortrait() = assertImportFooterTouch()

    @Test
    @Config(qualifiers="ru-w731dp-h411dp-land")
    fun importFooterReceivesTouchAboveNavigationLandscape() = assertImportFooterTouch()

    private fun assertImportFooterTouch() {
        var confirmed = false
        var dismissed = false
        lateinit var dialogView: android.view.View
        compose.setContent {
            AssignmentDialog(onDismissRequest={dismissed=true}, expanded=true,
                title={
                    val view=androidx.compose.ui.platform.LocalView.current
                    SideEffect { dialogView=view }
                    Text("Добавление материалов")
                },
                text={
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier
                    ) { Text("Люди"); Text("Теги"); Text("Коллекция") }
                },
                confirmButton={PrimaryAction(onClick={confirmed=true}){Text("Готово")}},
                dismissButton={SecondaryAction(onClick={dismissed=true}){Text("Отмена")}})
        }
        compose.waitForIdle()
        // Explicit nonzero system-bar insets, including a landscape side bar.
        val inset=androidx.core.graphics.Insets.of(0, 24, 36, 64)
        val type=androidx.core.view.WindowInsetsCompat.Type.systemBars()
        compose.runOnIdle {
            val value=androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(type,inset).setInsetsIgnoringVisibility(type,inset)
                .setVisible(type,true).build()
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(dialogView,value)
        }
        compose.waitForIdle()
        val footer=compose.onNodeWithTag("assignment_footer").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val viewport=compose.onNodeWithTag("protected_window_viewport",useUnmergedTree=true)
            .fetchSemanticsNode().boundsInRoot
        val surface=compose.onNodeWithTag("assignment_dialog",useUnmergedTree=true)
            .fetchSemanticsNode().boundsInRoot
        val density=compose.activity.resources.displayMetrics.density
        val reserve=(64*density).toInt()+(12*density).toInt()
        assertTrue("Entire dialog must end before the navigation area",
            surface.bottom<=viewport.bottom-maxOf(reserve,inset.bottom+(12*density).toInt())+2f)
        assertTrue("Footer must remain inside the dialog",footer.bottom<=surface.bottom+1f)
        assertTrue("Footer must clear side navigation",footer.right<=viewport.right-inset.right+1f)
        compose.onNodeWithText("Готово").assertIsDisplayed().performTouchInput { click(center) }
        compose.runOnIdle { assertTrue(confirmed); assertFalse(dismissed) }
        compose.onNodeWithText("Отмена").assertIsDisplayed().performTouchInput { click(center) }
        compose.runOnIdle { assertTrue(dismissed) }
    }


    @Test fun missingInsetsStillReserveNavigationSpace() {
        val zero=androidx.core.graphics.Insets.NONE
        val portrait=resolveProtectedDialogInsets(zero,zero,64,12,false)
        assertEquals(76,portrait.bottom)
        val landscape=resolveProtectedDialogInsets(zero,zero,64,12,true)
        assertEquals(76,landscape.bottom)
        assertEquals(76,landscape.left)
        assertEquals(76,landscape.right)
        assertEquals(320,resolveProtectedDialogInsets(zero,zero,64,12,false,320).bottom)
        val understated=androidx.core.graphics.Insets.of(0,24,0,24)
        assertEquals(76,resolveProtectedDialogInsets(understated,understated,64,12,false).bottom)
        val largeNav=androidx.core.graphics.Insets.of(0,24,0,96)
        assertEquals(108,resolveProtectedDialogInsets(largeNav,largeNav,64,12,false).bottom)
        val sideNav=androidx.core.graphics.Insets.of(0,0,96,0)
        val side=resolveProtectedDialogInsets(sideNav,sideNav,64,12,true)
        assertEquals(108,side.right)
        assertEquals(0,side.left)
        assertEquals(76,side.bottom)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun realFilterApplyButtonAboveNavigationPortrait() = assertFilterApply("filters-portrait.png")
    @Test
    @Config(qualifiers="ru-w731dp-h411dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun realFilterApplyButtonAboveNavigationLandscape() = assertFilterApply("filters-landscape.png")

    private fun assertFilterApply(screenshot: String){
        val db=Room.inMemoryDatabaseBuilder(compose.activity,CatalogDatabase::class.java).build()
        var applied=false
        try{
            compose.setContent {
                ArcanumTheme {
                    LibraryFiltersSheet(db, com.domenota.arcanum.database.LibraryQuery(), { true },
                        null, null, null, null, onClose = {}, onApply = { applied = true })
                }
            }
            compose.waitUntil(20_000) {
                compose.onAllNodes(hasTestTag("library_filters_apply") and isEnabled())
                    .fetchSemanticsNodes().isNotEmpty()
            }
            val viewport=compose.onNodeWithTag("protected_window_viewport",useUnmergedTree=true)
                .fetchSemanticsNode().boundsInRoot
            val button=compose.onNodeWithTag("library_filters_apply").assertIsDisplayed()
            val bounds=button.fetchSemanticsNode().boundsInRoot
            val density=compose.activity.resources.displayMetrics.density
            assertTrue("Real filter footer must reserve navigation floor plus clearance",
                bounds.bottom<=viewport.bottom-76*density+2f)
            captureDialog(screenshot)
            button.performTouchInput{click(center)}
            compose.runOnIdle{assertTrue(applied)}
        }finally{db.close()}
    }

    @Test fun fullscreenPdfEditorShellUsesSafeViewportWithoutOuterMargin() {
        compose.setContent {
            AssignmentDialog({},title={Text("Редактор PDF")},text={Text("Страница")},
                confirmButton={TextButton(onClick={}){Text("Сохранить")}},expanded=true,fullEditor=true)
        }
        val safe=compose.onNodeWithTag("protected_window_safe_content",useUnmergedTree=true)
            .fetchSemanticsNode().boundsInRoot
        val surface=compose.onNodeWithTag("assignment_dialog",useUnmergedTree=true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(safe,surface)
    }

    @Test fun materialSourceCopyPreservesAddressAndRequiresAuthorization(){
        val context=compose.activity
        val clipboard=context.getSystemService(android.content.ClipboardManager::class.java)
        val address="https://example.org/a?x=1&y=2"
        assertTrue(copyMaterialSourceToClipboard(context,address){true})
        assertEquals(address,clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertTrue(clipboard.primaryClipDescription?.extras?.getBoolean("android.content.extra.IS_SENSITIVE")==true)
        assertFalse(copyMaterialSourceToClipboard(context,"https://example.org/other"){false})
        assertEquals(address,clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    @Config(qualifiers = "ru-w640dp-h320dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun shortLandscapeAssignmentKeepsTouchActionsAboveKeyboard() {
        var saves = 0
        var cancels = 0
        lateinit var dialogView: android.view.View
        compose.setContent {
            var term by remember { mutableStateOf("") }
            ArcanumTheme {
                AssignmentDialog(
                    onDismissRequest = { cancels++ },
                    title = {
                        val view = androidx.compose.ui.platform.LocalView.current
                        SideEffect { dialogView = view }
                        Text("Назначить категории и связи для выбранных материалов")
                    },
                    text = {
                        AssignmentSearchField(term, { term = it }, "TAG", true)
                        AssignmentResults("TAG", List(20) { DirectoryRow("$it", "Тег $it", 0) }, true, {})
                    },
                    confirmButton = { PrimaryAction(onClick = { saves++ }) { Text("Сохранить") } },
                    dismissButton = { SecondaryAction(onClick = { cancels++ }) { Text("Отмена") } },
                )
            }
        }
        compose.onNodeWithTag("assignment_search").performClick().performTextInput("Тег")
        compose.runOnIdle {
            val bars = androidx.core.view.WindowInsetsCompat.Type.systemBars()
            val ime = androidx.core.view.WindowInsetsCompat.Type.ime()
            val barInsets = androidx.core.graphics.Insets.of(0, 24, 36, 24)
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(
                dialogView,
                androidx.core.view.WindowInsetsCompat.Builder()
                    .setInsets(bars, barInsets).setInsetsIgnoringVisibility(bars, barInsets)
                    .setVisible(bars, true)
                    .setInsets(ime, androidx.core.graphics.Insets.of(0, 0, 0, 154))
                    .setVisible(ime, true).build(),
            )
        }
        val bounds = compose.onNodeWithTag("assignment_footer").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val viewport = compose.onNodeWithTag("protected_window_viewport", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.bottom <= viewport.bottom - 154 + 1)
        captureDialog("assignment-landscape.png")
        compose.onNodeWithText("Сохранить").assertIsDisplayed().performTouchInput { click(center) }
        compose.onNodeWithText("Отмена").assertIsDisplayed().performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(1, saves); assertEquals(1, cancels) }
    }

    @Test
    @Config(qualifiers="ru-w853dp-h384dp-land")
    fun generalDialogActionsStayVisibleWithLongBody() {
        var saves=0
        var cancels=0
        compose.setContent {
            ArcanumTheme {
                ArcanumAlertDialog(onDismissRequest={cancels++},
                    title={Text("Изменить сведения")},
                    text={
                        androidx.compose.foundation.layout.Column {
                            repeat(40){Text("Строка "+it)}
                        }
                    },
                    confirmButton={PrimaryAction(onClick={saves++}){Text("Сохранить")}},
                    dismissButton={SecondaryAction(onClick={cancels++}){Text("Отмена")}})
            }
        }
        compose.onNodeWithText("Сохранить").assertIsDisplayed().performTouchInput { click(center) }
        compose.onNodeWithText("Отмена").assertIsDisplayed().performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(1,saves);assertEquals(1,cancels) }
    }

    private fun captureDialog(name: String) {
        System.getenv("ARCANUM_QA_SCREENSHOTS")?.let { folder ->
            compose.runOnIdle {
                val dialog = requireNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
                val decor = requireNotNull(dialog.window).decorView
                assertTrue(decor.width > 0 && decor.height > 0)
                val bitmap = android.graphics.Bitmap.createBitmap(
                    decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888,
                )
                try {
                    decor.draw(android.graphics.Canvas(bitmap))
                    val directory = java.io.File(folder)
                    check(directory.isDirectory || directory.mkdirs())
                    java.io.File(directory, name).outputStream().use {
                        assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun assertStableResults(compact:Boolean) {
        var term by mutableStateOf("")
        var matches by mutableStateOf(emptyList<DirectoryRow>())
        var loading by mutableStateOf(false)
        compose.setContent {
            AssignmentDialog({},compact=compact,title={Text("Теги")},text={
                AssignmentSearchField(term,{term=it},"TAG",true)
                AssignmentResults("TAG",matches,true,{},if(!loading && term.isNotBlank() && matches.isEmpty())"Создать «"+term+"»" else null,{},compact=compact,loading=loading)
            },confirmButton={TextButton(onClick={}){Text("Сохранить")}})
        }
        compose.onNodeWithTag("assignment_search").performClick()
        compose.onNodeWithTag("assignment_search").performTextInput("Лес")
        compose.waitForIdle()
        val tags=listOf("assignment_dialog","assignment_title","assignment_search","assignment_footer","assignment_results")
        fun bounds()=tags.map{compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot}
        val before=bounds()
        compose.runOnIdle{loading=true;matches=emptyList()}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.runOnIdle{loading=false}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.runOnIdle{matches=List(40){DirectoryRow("id"+it,"Лес "+it,0)}}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.onNodeWithTag("assignment_search").assertIsFocused().performTextInput("а")
        compose.runOnIdle{matches=emptyList()}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.onNodeWithText("Создать «Леса»").assertHasClickAction()
    }
}
