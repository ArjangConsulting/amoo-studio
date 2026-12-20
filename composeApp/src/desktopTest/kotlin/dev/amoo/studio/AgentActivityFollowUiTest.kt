package dev.amoo.studio

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.maniramezan.kmpcomponents.KmpTheme
import io.github.maniramezan.kmpcomponents.LocalReduceMotionEnabled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Drives the Run-activity timeline with pushed agent events: a reader at its end follows the newest card, a reader who scrolled back is left alone. */
@OptIn(ExperimentalTestApi::class)
class AgentActivityFollowUiTest {
	private val ready = ConnectionState.Ready("1", STUDIO_PROTOCOL_VERSION, listOf("chat.send", AGENT_RUNS_CAPABILITY))

	@Test
	fun cardsAppendedWhileTheReaderIsAtTheEndAreFollowed() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		val state = showRun(runWith(messages = 0), reduceMotion = true)
		waitForIdle()

		for (number in 1..OVERFLOWING_MESSAGES) {
			deliver(state, message(number))
			waitForIdle()
			assertFollowed("Message $number.")
		}
	}

	@Test
	fun aGrowingStreamingCardThatFitsIsFollowedToItsEndWithoutAnimation() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		val state = showRun(runWith(OVERFLOWING_MESSAGES), reduceMotion = true)
		readAtTheEnd()

		for (line in 1..5) {
			deliver(state, delta(if (line == 1) "Line 1" else "\nLine $line"))
			waitForIdle()
			assertFollowed("Line $line")
		}
		mainClock.autoAdvance = false
		deliver(state, delta("\nLine 6\nLine 7\nLine 8"))
		val positions = framePositions("Line 1")

		assertTrue(positions.distinct().size <= 2, "the card moved through ${positions.distinct()} instead of snapping while motion is reduced")
		assertFollowed("Line 8")
	}

	@Test
	fun aReaderWhoScrolledBackIsNotMovedByNewCardsOrStreamedText() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		val state = showRun(runWith(OVERFLOWING_MESSAGES), reduceMotion = true)
		readAtTheEnd()
		// A slow drag rather than a fling, so the distance does not depend on fling physics.
		timeline().performTouchInput {
			down(center)
			repeat(DRAG_STEPS) { moveBy(Offset(0f, 12f), delayMillis = 50) }
			up()
		}
		waitForIdle()
		assertTrue(canScrollForward())
		val anchor = onNodeWithText("Message ${OVERFLOWING_MESSAGES - 2}.").fetchSemanticsNode().boundsInRoot

		deliver(state, message(OVERFLOWING_MESSAGES + 1))
		waitForIdle()
		for (line in 1..3) {
			deliver(state, delta("Line $line\n"))
			waitForIdle()
		}

		assertEquals(anchor, onNodeWithText("Message ${OVERFLOWING_MESSAGES - 2}.").fetchSemanticsNode().boundsInRoot)
		assertOffScreen("Message ${OVERFLOWING_MESSAGES + 1}.")
		assertOffScreen("Line 1")
	}

	@Test
	fun streamedTextRevealedWithMotionIsFollowedToItsEnd() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		val state = showRun(runWith(OVERFLOWING_MESSAGES), reduceMotion = false)
		readAtTheEnd()

		for (chunk in 1..4) {
			deliver(state, delta("${if (chunk == 1) "" else "\n"}Chunk $chunk begins\nChunk $chunk ends"))
			waitForIdle()
			assertFollowed("Chunk $chunk ends")
		}
	}

	@Test
	fun theMessageThatReplacesTheStreamedTextAndTheNextStreamAreFollowed() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		val state = showRun(runWith(OVERFLOWING_MESSAGES), reduceMotion = true)
		readAtTheEnd()

		deliver(state, delta("Signed in\nand opened the home screen"))
		waitForIdle()
		deliver(state, AgentEvent(RUN_ID, OVERFLOWING_MESSAGES + 1, AgentEventKind.AssistantMessage, text = "Signed in\nand opened the home screen."))
		waitForIdle()
		assertFollowed("opened the home screen.")
		deliver(state, message(OVERFLOWING_MESSAGES + 2))
		waitForIdle()
		assertFollowed("Message ${OVERFLOWING_MESSAGES + 2}.")
		deliver(state, delta("Checking the profile"))
		waitForIdle()
		assertFollowed("Checking the profile")
	}

	@Test
	fun aResultLandingOnTheLastToolCardIsFollowed() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		val state = showRun(runWith(OVERFLOWING_MESSAGES), reduceMotion = true)
		readAtTheEnd()

		deliver(state, AgentEvent(RUN_ID, OVERFLOWING_MESSAGES + 1, AgentEventKind.ToolCall, callId = "c1", tool = "tap_element", arguments = mapOf("label" to "Sign in")))
		waitForIdle()
		assertFollowed("tap_element")
		deliver(state, AgentEvent(RUN_ID, OVERFLOWING_MESSAGES + 2, AgentEventKind.ToolResult, callId = "c1", tool = "tap_element", ok = true, text = "Tapped the button\nThe home screen appeared"))
		waitForIdle()
		assertFollowed("The home screen appeared")
	}

	@Test
	fun anOverflowingTimelineOpensAtItsLatestCard() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		showRun(runWith(OVERFLOWING_MESSAGES), reduceMotion = true)
		waitForIdle()

		assertFollowed("Message $OVERFLOWING_MESSAGES.")
	}

	/**
	 * Records, without asserting, what a reader sees while motion is reduced and the streamed text outgrows the viewport:
	 * whether the card keeps moving after the frame that lays it out, and whether deltas a frame apart are still followed.
	 */
	@Test
	fun observeAStreamingCardTallerThanTheViewportWhileMotionIsReduced() = runDesktopComposeUiTest(width = WINDOW_SIZE, height = WINDOW_SIZE) {
		val state = showRun(runWith(OVERFLOWING_MESSAGES), reduceMotion = true)
		readAtTheEnd()
		val viewport = timeline().fetchSemanticsNode().boundsInRoot
		deliver(state, delta("Tall line 1"))
		waitForIdle()
		mainClock.autoAdvance = false

		deliver(state, delta((2..TALL_LINES).joinToString("") { "\nTall line $it" }))
		val outgrown = frameTrace("Tall line 1")
		deliver(state, delta("\nSpaced"))
		val spaced = frameTrace("Tall line 1")
		for (number in 1..3) {
			deliver(state, delta("\nRapid $number"))
			mainClock.advanceTimeByFrame()
		}
		val rapid = frameTrace("Tall line 1")
		mainClock.autoAdvance = true
		deliver(state, message(OVERFLOWING_MESSAGES + 1))
		readAtTheEnd(lastIndex = OVERFLOWING_MESSAGES + 1)
		mainClock.autoAdvance = false
		deliver(state, delta((1..TALL_LINES).joinToString("\n") { "Whole line $it" }))
		val whole = frameTrace("Whole line 1")

		println("$OBSERVATION viewport ${viewport.top.toInt()}..${viewport.bottom.toInt()}; an entry is frame:top..end of the streamed text, listed when it changes, with + while the timeline can still scroll forward")
		println("$OBSERVATION a one-line card grows to $TALL_LINES lines: $outgrown")
		println("$OBSERVATION one more line, $SETTLING_FRAMES frames later: $spaced")
		println("$OBSERVATION three more lines one frame apart: $rapid")
		println("$OBSERVATION a new card whose first delta is $TALL_LINES lines: $whole")
	}

	private fun runWith(messages: Int): AgentRunState = (1..messages).fold(AgentRunState(RUN_ID, "Sign in").applying(AgentEvent(RUN_ID, 0, AgentEventKind.SessionStarted, sessionId = "s-1"))) { run, number -> run.applying(message(number)) }

	private fun message(number: Int) = AgentEvent(RUN_ID, number, AgentEventKind.AssistantMessage, text = "Message $number.")

	private fun delta(text: String) = AgentEvent(RUN_ID, 0, AgentEventKind.AssistantDelta, text = text)

	private fun ComposeUiTest.showRun(run: AgentRunState, reduceMotion: Boolean): MutableState<StudioState> {
		val state = mutableStateOf(StudioState(connection = ready, agentRun = run))
		setContent {
			KmpTheme {
				CompositionLocalProvider(LocalReduceMotionEnabled provides reduceMotion, LocalScreenshotLoader provides ScreenshotLoader.None) { AiTestingContent(state.value) {} }
			}
		}
		return state
	}

	private fun ComposeUiTest.deliver(state: MutableState<StudioState>, event: AgentEvent) {
		runOnUiThread { state.value = state.value.copy(agentRun = checkNotNull(state.value.agentRun).applying(event)) }
	}

	private fun ComposeUiTest.timeline() = onNode(hasScrollToIndexAction())

	/** Puts the reader at the end the way scrolling there would, so a test does not depend on how the timeline opens. */
	private fun ComposeUiTest.readAtTheEnd(lastIndex: Int = OVERFLOWING_MESSAGES) {
		waitForIdle()
		timeline().performScrollToIndex(lastIndex)
		waitForIdle()
		assertFalse(canScrollForward())
	}

	/** The timeline reports its end to accessibility as a scroll position equal to its maximum. */
	private fun ComposeUiTest.canScrollForward(): Boolean {
		val range = checkNotNull(timeline().fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
		return runOnUiThread { range.value() < range.maxValue() }
	}

	private fun ComposeUiTest.assertFollowed(text: String) {
		val viewport = timeline().fetchSemanticsNode().boundsInRoot
		val node = onNodeWithText(text, substring = true).fetchSemanticsNode()
		// Position plus size is the unclipped end; bounds are clipped to the timeline.
		val end = node.positionInRoot.y + node.size.height
		assertTrue(end <= viewport.bottom, "\"$text\" ends at $end, below the timeline's end at ${viewport.bottom}")
		assertFalse(canScrollForward(), "the timeline is not at its end after \"$text\"")
	}

	private fun ComposeUiTest.assertOffScreen(text: String) {
		val viewport = timeline().fetchSemanticsNode().boundsInRoot
		assertTrue(onAllNodesWithText(text, substring = true).fetchSemanticsNodes().none { it.boundsInRoot.overlaps(viewport) }, "\"$text\" is on screen")
	}

	/** Where [text] starts after each of the next frames; a snap passes through no position between the first and the last. */
	private fun ComposeUiTest.framePositions(text: String): List<Float?> = List(SETTLING_FRAMES) {
		mainClock.advanceTimeByFrame()
		onAllNodesWithText(text, substring = true).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
	}

	/** Where [text] is before and after each of the next frames, as `frame:top..end`, keeping only the frames in which it changed. */
	private fun ComposeUiTest.frameTrace(text: String): String {
		val frames = List(SETTLING_FRAMES + 1) { frame ->
			if (frame > 0) mainClock.advanceTimeByFrame()
			val node = onAllNodesWithText(text, substring = true).fetchSemanticsNodes().firstOrNull()
			"${node?.positionInRoot?.y?.toInt()}..${node?.let { it.positionInRoot.y + it.size.height }?.toInt()}${if (canScrollForward()) "+" else ""}"
		}
		return frames.withIndex().filter { (index, frame) -> index == 0 || frames[index - 1] != frame }.joinToString(" ") { (index, frame) -> "$index:$frame" }
	}

	private companion object {
		const val RUN_ID = "run-1"
		const val WINDOW_SIZE = 800
		const val OVERFLOWING_MESSAGES = 8
		const val TALL_LINES = 30
		const val DRAG_STEPS = 10
		const val SETTLING_FRAMES = 60
		const val OBSERVATION = "[run-activity follow]"
	}
}
