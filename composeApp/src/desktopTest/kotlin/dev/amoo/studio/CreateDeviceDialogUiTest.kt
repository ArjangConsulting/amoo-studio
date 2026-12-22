package dev.amoo.studio

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import io.github.maniramezan.kmpcomponents.KmpTheme
import io.github.maniramezan.kmpcomponents.LocalReduceMotionEnabled
import io.github.maniramezan.testcommons.CallRecorder
import io.github.maniramezan.testcommons.compose.assertMinimumTouchTarget
import io.github.maniramezan.testcommons.compose.captureToPng
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Drives the create-device dialog through real interactions, reducing events into state like the app does. */
@OptIn(ExperimentalTestApi::class)
class CreateDeviceDialogUiTest {
	@Composable private fun Host(content: @Composable () -> Unit) {
		KmpTheme { CompositionLocalProvider(LocalReduceMotionEnabled provides true) { content() } }
	}

	private fun macCreateDeviceState() = StudioState(hostPlatform = HostPlatform.MacOS).reduce(StudioEvent.RequestCreateDevice)

	@Test
	fun offersEveryPlatformTheHostSupportsAndSwitchesPlaceholders() = runComposeUiTest {
		val events = CallRecorder<StudioEvent>()
		var state by mutableStateOf(macCreateDeviceState())
		setContent { Host { CreateDeviceDialog(state, requireNotNull(state.createDevice)) { events.record(it); state = state.reduce(it) } } }

		onNodeWithText("iOS").assertExists()
		onNodeWithText("Android").assertExists()
		onNodeWithText("Name").performClick()
		onNodeWithText("Amoo iPhone").assertExists()

		onNodeWithText("Android").performClick()
		assertTrue(StudioEvent.ChangeCreateDevicePlatform(TestPlatform.Android) in events.values())
		assertEquals(TestPlatform.Android, state.createDevice?.platform)
		onNodeWithText("Name").performClick()
		onNodeWithText("Amoo Pixel").assertExists()
	}

	@Test
	fun linuxHostsOnlyOfferAndroid() = runComposeUiTest {
		val state = StudioState(hostPlatform = HostPlatform.Linux).reduce(StudioEvent.RequestCreateDevice)
		setContent { Host { CreateDeviceDialog(state, requireNotNull(state.createDevice)) {} } }

		onNodeWithText("Android").assertExists()
		onNodeWithText("iOS").assertDoesNotExist()
	}

	@Test
	fun tabMovesFocusNameThenRuntimeThenDeviceTypeAndFieldsEmitChangeEvents() = runComposeUiTest {
		val events = CallRecorder<StudioEvent>()
		var state by mutableStateOf(macCreateDeviceState())
		setContent { Host { CreateDeviceDialog(state, requireNotNull(state.createDevice)) { events.record(it); state = state.reduce(it) } } }

		onNodeWithText("Name").performClick()
		onNodeWithText("Name").assertIsFocused()
		onNodeWithText("Name").performTextInput("Test phone")

		onNodeWithText("Name").performKeyInput { pressKey(Key.Tab) }
		onNodeWithText("Runtime / system image").assertIsFocused()
		onNodeWithText("Runtime / system image").performTextInput("iOS 26.0")

		onNodeWithText("Runtime / system image").performKeyInput { pressKey(Key.Tab) }
		onNodeWithText("Device type").assertIsFocused()
		onNodeWithText("Device type").performTextInput("iPhone 17")

		assertEquals(CreateDeviceState(TestPlatform.Ios, "Test phone", "iOS 26.0", "iPhone 17"), state.createDevice)
		assertTrue(StudioEvent.ChangeCreateDeviceName("Test phone") in events.values())
		assertTrue(StudioEvent.ChangeCreateDeviceRuntime("iOS 26.0") in events.values())
		assertTrue(StudioEvent.ChangeCreateDeviceType("iPhone 17") in events.values())
	}

	@Test
	fun createStaysDisabledUntilAllThreeFieldsHaveContent() = runComposeUiTest {
		var state by mutableStateOf(macCreateDeviceState())
		setContent { Host { CreateDeviceDialog(state, requireNotNull(state.createDevice)) { state = state.reduce(it) } } }

		onNodeWithText("Create").assertIsNotEnabled()
		onNodeWithText("Name").performTextInput("Test phone")
		onNodeWithText("Create").assertIsNotEnabled()
		onNodeWithText("Runtime / system image").performTextInput("iOS 26.0")
		onNodeWithText("Create").assertIsNotEnabled()
		onNodeWithText("Device type").performTextInput("   ")
		onNodeWithText("Create").assertIsNotEnabled()
		onNodeWithText("Device type").performTextInput("iPhone 17")
		onNodeWithText("Create").assertIsEnabled()
	}

	@Test
	fun cancelEmitsCancelAndDismissesTheForm() = runComposeUiTest {
		val events = CallRecorder<StudioEvent>()
		var state by mutableStateOf(macCreateDeviceState())
		setContent { Host { state.createDevice?.let { form -> CreateDeviceDialog(state, form) { events.record(it); state = state.reduce(it) } } } }

		onNodeWithText("Cancel").performClick()

		assertEquals(listOf<StudioEvent>(StudioEvent.CancelCreateDevice), events.values())
		assertEquals(null, state.createDevice)
	}

	@Test
	fun aBackEventEmitsCancelAndDismissesTheForm() = runComposeUiTest {
		val events = CallRecorder<StudioEvent>()
		val back = DirectNavigationEventInput()
		var state by mutableStateOf(macCreateDeviceState())
		setContent { Host { BackInput(back) { state.createDevice?.let { form -> CreateDeviceDialog(state, form) { events.record(it); state = state.reduce(it) } } } } }

		runOnIdle { back.backCompleted() }
		waitForIdle()

		assertEquals(listOf<StudioEvent>(StudioEvent.CancelCreateDevice), events.values())
		assertEquals(null, state.createDevice)
	}

	@Test
	fun anOutsideClickEmitsCancelAndDismissesTheForm() = runComposeUiTest {
		val events = CallRecorder<StudioEvent>()
		var state by mutableStateOf(macCreateDeviceState())
		setContent { Host { state.createDevice?.let { form -> CreateDeviceDialog(state, form) { events.record(it); state = state.reduce(it) } } } }

		onAllNodes(isRoot())[1].performTouchInput { click(Offset(1f, 1f)) }
		waitForIdle()

		assertEquals(listOf<StudioEvent>(StudioEvent.CancelCreateDevice), events.values())
		assertEquals(null, state.createDevice)
	}

	@Composable private fun BackInput(input: DirectNavigationEventInput, content: @Composable () -> Unit) {
		val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
		DisposableEffect(dispatcher) {
			dispatcher.addInput(input)
			onDispose { dispatcher.removeInput(input) }
		}
		content()
	}

	@Test
	fun createEmitsConfirmWithTheEnteredPayload() = runComposeUiTest {
		val events = CallRecorder<StudioEvent>()
		val seen = mutableListOf<CreateDeviceState?>()
		var state by mutableStateOf(macCreateDeviceState())
		setContent {
			Host {
				CreateDeviceDialog(state, requireNotNull(state.createDevice)) {
					if (it == StudioEvent.ConfirmCreateDevice) seen += state.createDevice
					events.record(it)
					state = state.reduce(it)
				}
			}
		}

		onNodeWithText("Android").performClick()
		onNodeWithText("Name").performTextInput("Test pixel")
		onNodeWithText("Runtime / system image").performTextInput("android-36")
		onNodeWithText("Device type").performTextInput("pixel_9")
		onNodeWithText("Create").assertIsEnabled().performClick()

		assertTrue(StudioEvent.ConfirmCreateDevice in events.values())
		assertEquals(listOf<CreateDeviceState?>(CreateDeviceState(TestPlatform.Android, "Test pixel", "android-36", "pixel_9")), seen)
	}

	@Test
	fun actionsAndEveryFieldStayReachableAtTheMinimumWindowWithDoubleFontScale() =
		assertDialogReachable(StudioPreferences.MIN_WINDOW_WIDTH, StudioPreferences.MIN_WINDOW_HEIGHT, fontScale = 2f)

	@Test
	fun actionsAndEveryFieldStayReachableInAVerySmallWindowAtNormalFontScale() =
		assertDialogReachable(SMALL_WINDOW_WIDTH, SMALL_WINDOW_HEIGHT, fontScale = 1f)

	@Test
	fun actionsAndEveryFieldStayReachableInAVerySmallWindowWithDoubleFontScale() =
		assertDialogReachable(SMALL_WINDOW_WIDTH, SMALL_WINDOW_HEIGHT, fontScale = 2f)

	@Test
	fun capturesTheDialogAtNormalAndDoubleFontScaleInTheMinimumWindow() {
		val output = File("build/reports/ui-integration").apply { mkdirs() }
		for ((name, fontScale) in listOf("1x" to 1f, "2x" to 2f)) {
			runDesktopComposeUiTest(width = StudioPreferences.MIN_WINDOW_WIDTH, height = StudioPreferences.MIN_WINDOW_HEIGHT) {
				val state = macCreateDeviceState()
				setContent { ScaledHost(fontScale) { Surface(Modifier.fillMaxSize()) { CreateDeviceDialog(state, requireNotNull(state.createDevice)) {} } } }
				onNodeWithText("Create").assertIsDisplayed()
				File(output, "create-device-dialog-$name.png").writeBytes(onAllNodes(isRoot())[0].captureToPng())
			}
		}
	}

	@Composable private fun ScaledHost(fontScale: Float, content: @Composable () -> Unit) {
		val density = LocalDensity.current
		CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) { Host(content) }
	}

	private fun assertDialogReachable(width: Int, height: Int, fontScale: Float) = runDesktopComposeUiTest(width = width, height = height) {
		val state = macCreateDeviceState()
		setContent { ScaledHost(fontScale) { CreateDeviceDialog(state, requireNotNull(state.createDevice)) {} } }

		onNodeWithText("Create").assertIsDisplayed().assertMinimumTouchTarget()
		onNodeWithText("Cancel").assertIsDisplayed().assertMinimumTouchTarget()
		for (label in listOf("Name", "Runtime / system image", "Device type")) onNodeWithText(label).performScrollTo().assertIsDisplayed()
		onNodeWithText("Create").assertIsDisplayed()
		onNodeWithText("Cancel").assertIsDisplayed()
	}

	private companion object {
		const val SMALL_WINDOW_WIDTH = 480
		const val SMALL_WINDOW_HEIGHT = 320
	}
}
