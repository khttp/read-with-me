package com.example.musamer

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.musamer.domain.model.PageComment
import com.example.musamer.ui.reader.PageCommentsSheet
import com.example.musamer.ui.theme.AppearanceState
import com.example.musamer.ui.theme.MusamerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageCommentsSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val longText = (1..60).joinToString("\n") { "Line $it of a long comment" }
    private val comments = mutableStateListOf(
        comment(1, "Omar", "Can we talk about this part on Friday?", quote = "highlight it or leave a comment", minutesAgo = 5),
        comment(2, "Nour", longText, canEdit = true)
    )

    private fun comment(
        id: Long,
        author: String,
        text: String,
        quote: String? = null,
        canEdit: Boolean = false,
        minutesAgo: Int = 0
    ): PageComment {
        val createdAt = System.currentTimeMillis() - minutesAgo * 60_000L
        return PageComment(
            id, "shared://b1", 0, quote, text, createdAt, createdAt, null,
            isShared = true, canEdit = canEdit, authorDisplayName = author, authorUsername = author.lowercase()
        )
    }

    private fun showSheet() {
        val preferences = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("comments_sheet_test", Context.MODE_PRIVATE)
        compose.setContent {
            var draft by remember { mutableStateOf("") }
            var editingId by remember { mutableStateOf<Long?>(null) }
            var editDraft by remember { mutableStateOf("") }
            MusamerTheme(remember { AppearanceState(preferences) }) {
                PageCommentsSheet(
                    pageNumber = 23,
                    commentsOnPage = comments,
                    isSharedRoom = true,
                    canAddComment = true,
                    currentUserDisplayName = "Nour",
                    currentUserUsername = "nour",
                    commentDraft = draft,
                    quotedText = null,
                    editingCommentId = editingId,
                    editCommentDraft = editDraft,
                    onCommentDraftChange = { draft = it },
                    onRemoveQuote = {},
                    onEditCommentDraftChange = { editDraft = it },
                    onStartEditing = {
                        editDraft = it.content
                        editingId = it.id
                    },
                    onCancelEditing = { editingId = null },
                    onSaveEdit = { _, _ -> },
                    onRequestDelete = {},
                    onAddComment = {
                        comments += comment(comments.size + 1L, "Nour", it, canEdit = true)
                        draft = ""
                    },
                    onDismiss = {}
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun longCommentExpandsAndTheInputStaysVisible() {
        showSheet()
        compose.onNodeWithText("“highlight it or leave a comment”").assertIsDisplayed()
        compose.onNodeWithText("Add a comment").assertIsDisplayed()
        compose.onNodeWithText("Show more").performClick()
        compose.onNodeWithText("Add a comment").assertIsDisplayed()
        compose.onNodeWithText("Show less").performScrollTo().performClick()
        compose.onNodeWithText("Show more").assertIsDisplayed()
    }

    @Test
    fun addingACommentShowsItAndClearsTheInput() {
        showSheet()
        compose.onNodeWithText("Show more").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("See you then")
        compose.onNodeWithText("Add").performClick()
        compose.waitForIdle()
        assertEquals(3, comments.size)
        compose.onNodeWithText("See you then").assertIsDisplayed()
        compose.onNodeWithText("Add a comment").assertIsDisplayed()
    }

    @Test
    fun commentsShowWhenTheyWereAdded() {
        showSheet()
        compose.onNodeWithText("Omar · 5 min ago").assertIsDisplayed()
        compose.onNodeWithText("Just now").assertIsDisplayed()
    }

    @Test
    fun onlyOwnCommentsAreOnTheRightAndHaveAMenu() {
        comments[1] = comment(2, "Nour", "Yes", canEdit = true)
        showSheet()
        val other = compose.onNodeWithText("Can we talk about this part on Friday?")
            .fetchSemanticsNode().boundsInRoot
        val own = compose.onNodeWithText("Yes").fetchSemanticsNode().boundsInRoot
        assertTrue(own.left > other.left && own.right > other.right)
        compose.onNodeWithText("Can we talk about this part on Friday?")
            .performTouchInput { longClick() }
        compose.onNodeWithText("Delete").assertDoesNotExist()
    }

    @Test
    fun holdingAnOwnCommentOpensTheMenu() {
        comments[1] = comment(2, "Nour", "Yes", canEdit = true)
        showSheet()
        compose.onNodeWithText("Yes").performTouchInput { longClick() }
        compose.onNodeWithText("Delete").assertIsDisplayed()
    }

    @Test
    fun flingingToTheEndOfALongCommentDoesNotMoveTheSheet() {
        showSheet()
        compose.onNodeWithText("Show more").performClick()
        compose.waitForIdle()
        fun titleY() = compose.onNodeWithText("Page 24 comments").fetchSemanticsNode().positionInWindow.y
        val restingY = titleY()
        compose.mainClock.autoAdvance = false
        repeat(4) {
            compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(durationMillis = 60) }
            repeat(60) {
                compose.mainClock.advanceTimeByFrame()
                assertEquals(restingY, titleY(), 1f)
            }
        }
        // The same fling, started on the title instead of the list, has to settle.
        compose.onNodeWithText("Page 24 comments").performTouchInput {
            swipe(center, center.copy(y = center.y - 400f), durationMillis = 60)
        }
        repeat(120) { compose.mainClock.advanceTimeByFrame() }
        repeat(30) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals(restingY, titleY(), 1f)
        }
    }

    @Test
    fun arabicCommentsReadFromTheRight() {
        val arabic = "هل نناقش هذا الجزء يوم الجمعة؟"
        comments += comment(3, "Yara", arabic, quote = "مجموعة زاد للنشر")
        showSheet()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(arabic).performScrollTo()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(ResolvedTextDirection.Rtl, layouts.single().getParagraphDirection(0))
    }

    @Test
    fun anEmptyPageOpensAShortSheet() {
        comments.clear()
        showSheet()
        compose.onNodeWithText("No comments on this page yet.").assertIsDisplayed()
        val title = compose.onNodeWithText("Page 24 comments").fetchSemanticsNode()
        val screenHeight = InstrumentationRegistry.getInstrumentation().targetContext
            .resources.displayMetrics.heightPixels
        assertTrue(title.positionInWindow.y > screenHeight * 0.6f)
    }

    @Test
    fun aLongDraftKeepsAddVisibleAndIsLimited() {
        showSheet()
        compose.onNode(hasSetTextAction()).performTextReplacement("word\n".repeat(500))
        compose.onNodeWithText("Add").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("Too long: 2499 of 2000 characters").assertIsDisplayed()
    }

    @Test
    fun editingALongCommentKeepsSaveVisible() {
        showSheet()
        compose.onNodeWithText(longText).performTouchInput { longClick() }
        compose.onNodeWithText("Delete").assertIsDisplayed()
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save").assertIsDisplayed()
    }
}
