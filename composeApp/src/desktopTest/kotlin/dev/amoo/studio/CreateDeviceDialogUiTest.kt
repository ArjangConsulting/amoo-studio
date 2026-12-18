package dev.amoo.studio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.maniramezan.kmpcomponents.KmpTheme
import io.github.maniramezan.kmpcomponents.LocalReduceMotionEnabled
import io.github.maniramezan.testcommons.CallRecorder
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
}
