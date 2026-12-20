package com.blockadstv

import com.blockadstv.ui.KeyAction
import com.blockadstv.ui.KeyEventHandler
import com.blockadstv.ui.KeyEventHandler.Companion.ACTION_DOWN
import com.blockadstv.ui.KeyEventHandler.Companion.ACTION_UP
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_BACK
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_BOOKMARK
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_DPAD_CENTER
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_DPAD_DOWN
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_DPAD_LEFT
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_DPAD_RIGHT
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_DPAD_UP
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_ENTER
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_MEDIA_FAST_FORWARD
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_MEDIA_PAUSE
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_MEDIA_PLAY
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_MEDIA_PLAY_PAUSE
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_MEDIA_REWIND
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_MENU
import com.blockadstv.ui.KeyEventHandler.Companion.KEYCODE_PROG_BLUE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KeyEventHandlerTest {

    private lateinit var handler: KeyEventHandler

    @Before
    fun setUp() {
        handler = KeyEventHandler()
    }

    @Test
    fun settingsKeys_openSettingsOnInitialDownAndConsumeRepeatsAndUp() {
        val settingsKeys = listOf(KEYCODE_MENU, KEYCODE_BOOKMARK, KEYCODE_PROG_BLUE)
        for (key in settingsKeys) {
            assertEquals(
                KeyAction.OpenSettings,
                handler.handleKeyEvent(key, ACTION_DOWN, 0, 100L, isSettingsOpen = false, isAtHome = true)
            )
            assertEquals(
                KeyAction.Consume,
                handler.handleKeyEvent(key, ACTION_DOWN, 1, 200L, isSettingsOpen = false, isAtHome = true)
            )
            assertEquals(
                KeyAction.Consume,
                handler.handleKeyEvent(key, ACTION_UP, 0, 250L, isSettingsOpen = false, isAtHome = true)
            )
        }
    }

    @Test
    fun shortBack_whenSettingsOpen_closesSettings() {
        assertEquals(
            KeyAction.Consume,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 1000L, isSettingsOpen = true, isAtHome = true)
        )
        assertEquals(
            KeyAction.CloseSettings,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 1150L, isSettingsOpen = true, isAtHome = true)
        )
    }

    @Test
    fun shortBack_whenNotAtHome_navigatesBackInWebView() {
        handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 1000L, isSettingsOpen = false, isAtHome = false)
        assertEquals(
            KeyAction.NavigateBackInWebView,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 1200L, isSettingsOpen = false, isAtHome = false)
        )
    }

    @Test
    fun doubleBackAtHome_withinTwoSeconds_exitsApp() {
        handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 1000L, isSettingsOpen = false, isAtHome = true)
        assertEquals(
            KeyAction.ShowExitPrompt,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 1100L, isSettingsOpen = false, isAtHome = true)
        )

        handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 2500L, isSettingsOpen = false, isAtHome = true)
        assertEquals(
            KeyAction.ExitApp,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 2600L, isSettingsOpen = false, isAtHome = true)
        )
    }

    @Test
    fun doubleBackAtHome_afterTwoSeconds_showsExitPromptAgain() {
        handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 1000L, isSettingsOpen = false, isAtHome = true)
        assertEquals(
            KeyAction.ShowExitPrompt,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 1100L, isSettingsOpen = false, isAtHome = true)
        )

        handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 4000L, isSettingsOpen = false, isAtHome = true)
        assertEquals(
            KeyAction.ShowExitPrompt,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 4100L, isSettingsOpen = false, isAtHome = true)
        )
    }

    @Test
    fun longPressBack_viaRepeatEvent_opensSettingsAndSwallowsRelease() {
        assertEquals(
            KeyAction.Consume,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 1000L, isSettingsOpen = false, isAtHome = false)
        )
        // Before 800ms threshold: still consumed
        assertEquals(
            KeyAction.Consume,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 1, 1500L, isSettingsOpen = false, isAtHome = false)
        )
        // At/after 800ms threshold: triggers OpenSettings
        assertEquals(
            KeyAction.OpenSettings,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 2, 1850L, isSettingsOpen = false, isAtHome = false)
        )
        // Release must be swallowed (no NavigateBackInWebView)
        assertEquals(
            KeyAction.Consume,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 1950L, isSettingsOpen = true, isAtHome = false)
        )
    }

    @Test
    fun longPressBack_viaTimeout_opensSettingsAndSwallowsRelease() {
        handler.handleKeyEvent(KEYCODE_BACK, ACTION_DOWN, 0, 1000L, isSettingsOpen = false, isAtHome = true)
        assertTrue(handler.isBackPressed())

        assertEquals(
            KeyAction.OpenSettings,
            handler.onBackLongPressTimeout(isSettingsOpen = false)
        )
        // Calling timeout a second time is a no-op
        assertEquals(
            KeyAction.Consume,
            handler.onBackLongPressTimeout(isSettingsOpen = true)
        )
        // Releasing after timeout must be swallowed
        assertEquals(
            KeyAction.Consume,
            handler.handleKeyEvent(KEYCODE_BACK, ACTION_UP, 0, 2100L, isSettingsOpen = true, isAtHome = true)
        )
        assertFalse(handler.isBackPressed())
    }

    @Test
    fun dpadAndMediaKeys_passThroughAndAreRecognized() {
        val dpadKeys = listOf(
            KEYCODE_DPAD_UP,
            KEYCODE_DPAD_DOWN,
            KEYCODE_DPAD_LEFT,
            KEYCODE_DPAD_RIGHT,
            KEYCODE_DPAD_CENTER,
            KEYCODE_ENTER
        )
        for (key in dpadKeys) {
            assertTrue(KeyEventHandler.isDpadKey(key))
            assertFalse(KeyEventHandler.isMediaKey(key))
            assertEquals(
                KeyAction.PassThrough,
                handler.handleKeyEvent(key, ACTION_DOWN, 0, 100L, isSettingsOpen = false, isAtHome = false)
            )
        }

        val mediaKeys = listOf(
            KEYCODE_MEDIA_PLAY_PAUSE,
            KEYCODE_MEDIA_PLAY,
            KEYCODE_MEDIA_PAUSE,
            KEYCODE_MEDIA_FAST_FORWARD,
            KEYCODE_MEDIA_REWIND
        )
        for (key in mediaKeys) {
            assertTrue(KeyEventHandler.isMediaKey(key))
            assertFalse(KeyEventHandler.isDpadKey(key))
            assertEquals(
                KeyAction.PassThrough,
                handler.handleKeyEvent(key, ACTION_DOWN, 0, 100L, isSettingsOpen = false, isAtHome = false)
            )
        }
    }

    @Test
    fun isHomeUrl_detectsYoutubeTvHomeCorrectly() {
        assertTrue(KeyEventHandler.isHomeUrl(null))
        assertTrue(KeyEventHandler.isHomeUrl("https://www.youtube.com/tv"))
        assertTrue(KeyEventHandler.isHomeUrl("https://www.youtube.com/tv#/"))
        assertTrue(KeyEventHandler.isHomeUrl("https://www.youtube.com/tv#/?launch=menu"))
        assertFalse(KeyEventHandler.isHomeUrl("https://www.youtube.com/tv#/watch?v=dQw4w9WgXcQ"))
        assertFalse(KeyEventHandler.isHomeUrl("https://www.youtube.com/tv#/search?q=music"))
    }
}
