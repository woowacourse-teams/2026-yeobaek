package com.yeobaek

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import java.io.File
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderCoverPresentationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val reader = ReaderViewerSettingsFixture(rule)
    private val files = mutableListOf<File>()
    private val servers = mutableListOf<CoverServer>()
    private val firstChapter = ChapterUiModel(1, 3, 1, 1, "두 세계")

    @After
    fun cleanUp() {
        servers.forEach(CoverServer::close)
        files.forEach(File::delete)
    }

    @Test
    fun unreadBookOpensOnItsOwnCoverAndOnlyLoadsOrReportsAfterScrollingToText() {
        val passages = (1..4).map(::passage)
        val applied = mutableListOf<Int?>()
        val reported = mutableListOf<Int>()
        var nextLoads = 0
        var previousLoads = 0
        reader.showReader(
            passages = passages,
            chapters = listOf(firstChapter),
            coverImageUrl = createCoverImage().toURI().toString(),
            showCoverOnEntry = true,
            initialReadingSequence = 0,
            totalPassageCount = 20,
            onInitialPositionApplied = { applied += it },
            onVisiblePassageChange = { reported += it.sequence },
            onLoadNext = { nextLoads++ },
            onLoadPrevious = { previousLoads++ },
        )
        val cover = rule.onNodeWithContentDescription("책 표지").assertIsDisplayed()
        val viewport = rule.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        val coverBounds = cover.getUnclippedBoundsInRoot()
        assertEquals((viewport.bottom - viewport.top).value, (coverBounds.bottom - coverBounds.top).value, 0.1f)
        rule.onNodeWithText(bodyText(passages.first())).assertIsNotDisplayed()
        rule.onNodeWithText("0%").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf<Int?>(null), applied)
            assertTrue(reported.isEmpty())
            assertEquals(0, nextLoads)
            assertEquals(0, previousLoads)
        }

        cover.performTouchInput { click() }
        rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsNotDisplayed()
        cover.performTouchInput { click() }
        rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsDisplayed()

        reader.dragReader()
        rule.onNodeWithContentDescription("뷰어 설정 열기").assertIsDisplayed()
        rule.onNodeWithText(firstChapter.title).assertIsDisplayed()
        rule.runOnIdle {
            assertTrue(1 in reported)
            assertTrue(nextLoads > 0)
        }
    }

    @Test
    fun resumingAtFirstPassageSkipsTheCover() {
        val first = passage(1)
        val applied = mutableListOf<Int?>()
        reader.showReader(
            passages = listOf(first),
            chapters = listOf(firstChapter),
            coverImageUrl = createCoverImage().toURI().toString(),
            onInitialPositionApplied = { applied += it },
        )

        rule.onNodeWithContentDescription("책 표지").assertIsNotDisplayed()
        rule.onNodeWithText(firstChapter.title).assertIsDisplayed()
        rule.onNodeWithText(bodyText(first)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf(1), applied) }
    }

    @Test
    fun resumingAtLaterPassageUsesItsCorrectListPosition() {
        val passages = (1..8).map(::passage)
        val applied = mutableListOf<Int?>()
        reader.showReader(
            passages = passages,
            coverImageUrl = createCoverImage().toURI().toString(),
            initialReadingSequence = 5,
            onInitialPositionApplied = { applied += it },
        )

        rule.onNodeWithText(bodyText(passages[4])).assertIsDisplayed()
        rule.onNodeWithText(bodyText(passages[3])).assertIsNotDisplayed()
        rule.onNodeWithContentDescription("책 표지").assertIsNotDisplayed()
        rule.runOnIdle { assertEquals(listOf(5), applied) }
    }

    @Test
    fun tableOfContentsReturnsToTheFirstChapterWithoutShowingTheCover() {
        val passages = (1..4).map { sequence ->
            passage(sequence).let { if (sequence == 4) it.copy(chapterId = 2) else it }
        }
        reader.showReader(
            passages = passages,
            chapters = listOf(firstChapter, ChapterUiModel(2, 4, 2, 4, "카인")),
            coverImageUrl = createCoverImage().toURI().toString(),
            initialReadingSequence = 4,
        )

        rule.onNodeWithContentDescription("목차 열기").performClick()
        rule.onNode(hasText(firstChapter.title) and hasAnyAncestor(isDialog())).performClick()

        rule.onNode(isDialog()).assertDoesNotExist()
        rule.onNodeWithText(firstChapter.title).assertIsDisplayed()
        rule.onNodeWithText(bodyText(passages.first())).assertIsDisplayed()
        rule.onNodeWithContentDescription("책 표지").assertIsNotDisplayed()
    }

    @Test
    fun successfulCoverPreservesTheWholeImageInsteadOfCroppingItsSides() {
        reader.showReader(
            coverImageUrl = createCoverImage().toURI().toString(),
            showCoverOnEntry = true,
            initialReadingSequence = 0,
        )
        waitForCoverState(null)
        val image = rule.onNodeWithContentDescription("책 표지").captureToImage().asAndroidBitmap()
        assertEquals(Color.RED, image.getPixel(image.width / 10, image.height / 2))
        assertEquals(Color.GREEN, image.getPixel(image.width / 2, image.height / 2))
        assertEquals(Color.BLUE, image.getPixel(image.width * 9 / 10, image.height / 2))
        val screenshot = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            .resolve("reader-cover-fit.png")
        screenshot.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun loadingAndSuccessKeepCoverAndTextPositionsStable() {
        assertImageResponseKeepsPositions(success = true)
    }

    @Test
    fun loadingAndFailureKeepCoverAndTextPositionsStable() {
        assertImageResponseKeepsPositions(success = false)
    }

    @Test
    fun blankCoverUrlDoesNotAddAnEmptyListItem() {
        reader.showReader(coverImageUrl = " ")

        rule.onNodeWithContentDescription("책 표지").assertDoesNotExist()
        val body = rule.onNodeWithText(reader.body).getUnclippedBoundsInRoot()
        val viewport = rule.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        assertEquals(viewport.top.value, body.top.value, 0.1f)
    }

    @Test
    fun prependingTheBookStartAndCoverPreservesTheVisiblePassage() {
        val passages = (2..12).map(::passage)
        var previousLoads = 0
        reader.showReader(
            passages = passages,
            coverImageUrl = createCoverImage().toURI().toString(),
            onLoadPrevious = { previousLoads++ },
        )
        val body = rule.onNodeWithText(bodyText(passages.first()))
        val before = body.getUnclippedBoundsInRoot()
        rule.runOnIdle { assertTrue(previousLoads > 0) }

        reader.replacePassages(listOf(passage(1)) + passages)

        body.assertIsDisplayed()
        assertEquals(before.top.value, body.getUnclippedBoundsInRoot().top.value, 0.1f)
        rule.onNodeWithContentDescription("책 표지").assertIsNotDisplayed()
    }

    @Test
    fun typographyChangesRestoreTheReadCharacterWithTheCoverBeforeThePassage() {
        reader.showReader(
            coverImageUrl = createCoverImage().toURI().toString(),
            chapters = listOf(firstChapter),
        )
        reader.dragReader()
        val anchor = reader.visibleText().firstVisibleCharacter(reader.body)
        assertTrue(anchor > 0)
        val reportsBefore = rule.runOnIdle { reader.reportedPassages }

        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        for ((label, value) in listOf("글자 크기" to 26f, "좌우 여백" to 60f)) {
            rule.onNodeWithContentDescription(label).performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { change -> assertTrue(change(value)) }
        }
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().performClick()

        reader.visibleText().assertAnchorAtTop(anchor)
        rule.onNodeWithContentDescription("책 표지").assertIsNotDisplayed()
        rule.runOnIdle { assertEquals(reportsBefore, reader.reportedPassages) }
    }

    @Test
    fun coverDoesNotExposeCommentsInLandscapeUntilTheBodyIsVisible() {
        val sentence = SentenceUiModel(1, 1, "댓글이 달린 문장을 읽습니다. ".repeat(50), 1)
        val passage = PassageUiModel(1, 1, 1, listOf(sentence))
        var visibleSentences = emptyList<Long>()
        reader.showReader(
            passages = listOf(passage),
            windowSize = DpSize(1_000.dp, 620.dp),
            coverImageUrl = createCoverImage().toURI().toString(),
            showCoverOnEntry = true,
            initialReadingSequence = 0,
            onVisibleCommentSentencesChange = { visibleSentences = it.map(SentenceUiModel::sentenceId) },
        )
        rule.runOnIdle { assertTrue(visibleSentences.isEmpty()) }

        val list = rule.onNode(hasScrollAction() and hasAnyDescendant(hasContentDescription("책 표지")))
        val scrollDistance = list.fetchSemanticsNode().size.height.toFloat()
        list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertTrue(scroll(0f, scrollDistance))
        }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(listOf(1L), visibleSentences) }
    }

    private fun assertImageResponseKeepsPositions(success: Boolean) {
        val file = createCoverImage()
        val server = CoverServer(if (success) file.readBytes() else null).also(servers::add)
        reader.showReader(
            coverImageUrl = server.url,
            showCoverOnEntry = true,
            initialReadingSequence = 0,
        )
        server.awaitRequest()
        rule.onNodeWithContentDescription("책 표지").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "표지 불러오는 중"),
        )
        reader.scrollReaderWithAccessibility()
        val cover = rule.onNodeWithContentDescription("책 표지")
        val text = rule.onNodeWithText(reader.body).assertIsDisplayed()
        val coverBefore = cover.getUnclippedBoundsInRoot()
        val textBefore = text.getUnclippedBoundsInRoot()

        server.respond()
        waitForCoverState(if (success) null else "표지 불러오기 실패")

        assertEquals(coverBefore, cover.getUnclippedBoundsInRoot())
        assertEquals(textBefore, text.getUnclippedBoundsInRoot())
    }

    private fun waitForCoverState(description: String?) {
        rule.waitUntil(10_000) {
            val node = rule.onAllNodesWithContentDescription("책 표지").fetchSemanticsNodes().singleOrNull()
            node != null && node.config.getOrNull(SemanticsProperties.StateDescription) == description
        }
        rule.waitForIdle()
    }

    private fun createCoverImage(): File {
        val file = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            .resolve("cover-${UUID.randomUUID()}.png")
        val image = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            val paint = Paint()
            for ((index, color) in listOf(Color.RED, Color.GREEN, Color.BLUE).withIndex()) {
                paint.color = color
                canvas.drawRect(index * 80f, 0f, (index + 1) * 80f, 120f, paint)
            }
            file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            image.recycle()
        }
        files += file
        return file
    }

    private fun passage(sequence: Int) = PassageUiModel(
        passageId = sequence.toLong(),
        sequence = sequence,
        chapterId = 1,
        sentences = listOf(SentenceUiModel(sequence.toLong(), 1, "$sequence 번째 문단입니다. ".repeat(60), 0)),
    )

    private fun bodyText(passage: PassageUiModel) = ReaderPassageText(passage.sentences).text

    private class CoverServer(private val image: ByteArray?) : AutoCloseable {
        private val server = ServerSocket(0)
        private val requestSeen = CountDownLatch(1)
        private val responseReady = CountDownLatch(1)
        private val executor = Executors.newSingleThreadExecutor()
        val url = "http://127.0.0.1:${server.localPort}/${UUID.randomUUID()}/cover.png"

        init {
            executor.submit {
                server.accept().use { socket ->
                    socket.soTimeout = 10_000
                    val input = socket.getInputStream().bufferedReader()
                    while (true) {
                        if (input.readLine().isNullOrEmpty()) break
                    }
                    requestSeen.countDown()
                    check(responseReady.await(15, TimeUnit.SECONDS))
                    val body = image ?: ByteArray(0)
                    val status = if (image != null) "200 OK" else "404 Not Found"
                    val headers = "HTTP/1.1 $status\r\nContent-Type: image/png\r\n" +
                        "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(headers.toByteArray(Charsets.US_ASCII))
                        write(body)
                        flush()
                    }
                }
            }
        }

        fun awaitRequest() {
            assertTrue("Coil should request the test cover", requestSeen.await(5, TimeUnit.SECONDS))
        }

        fun respond() = responseReady.countDown()

        override fun close() {
            responseReady.countDown()
            server.close()
            executor.shutdownNow()
        }
    }
}
