package com.blockadstv.ui

sealed class KeyAction {
    object PassThrough : KeyAction()
    object Consume : KeyAction()
    object OpenSettings : KeyAction()
    object CloseSettings : KeyAction()
    object NavigateBackInWebView : KeyAction()
    object ShowExitPrompt : KeyAction()
    object ExitApp : KeyAction()
}

/**
 * Pure Kotlin state/logic helper for Android TV remote key events.
 * Uses Android KeyEvent integer constants directly so it can be unit-tested on the JVM.
 */
class KeyEventHandler(
    private val longPressThresholdMs: Long = DEFAULT_LONG_PRESS_MS,
    private val doubleBackExitWindowMs: Long = DEFAULT_DOUBLE_BACK_EXIT_MS
) {

    private var backDownTimeMs: Long? = null
    private var backLongPressTriggered: Boolean = false
    private var lastBackAtHomeTimeMs: Long? = null

    fun handleKeyEvent(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        eventTimeMs: Long,
        isSettingsOpen: Boolean,
        isAtHome: Boolean
    ): KeyAction {
        if (isSettingsKey(keyCode)) {
            return if (action == ACTION_DOWN && repeatCount == 0) {
                KeyAction.OpenSettings
            } else {
                KeyAction.Consume
            }
        }

        if (keyCode == KEYCODE_BACK) {
            return handleBackKey(action, repeatCount, eventTimeMs, isSettingsOpen, isAtHome)
        }

        return KeyAction.PassThrough
    }

    private fun handleBackKey(
        action: Int,
        repeatCount: Int,
        eventTimeMs: Long,
        isSettingsOpen: Boolean,
        isAtHome: Boolean
    ): KeyAction {
        return when (action) {
            ACTION_DOWN -> {
                if (repeatCount == 0) {
                    backDownTimeMs = eventTimeMs
                    backLongPressTriggered = false
                    return KeyAction.Consume
                }
                val downTime = backDownTimeMs
                if (!backLongPressTriggered && downTime != null &&
                    eventTimeMs - downTime >= longPressThresholdMs
                ) {
                    backLongPressTriggered = true
                    return if (isSettingsOpen) KeyAction.Consume else KeyAction.OpenSettings
                }
                KeyAction.Consume
            }

            ACTION_UP -> {
                val downTime = backDownTimeMs
                val alreadyTriggered = backLongPressTriggered
                val heldLongEnough = downTime != null && eventTimeMs - downTime >= longPressThresholdMs

                backDownTimeMs = null
                backLongPressTriggered = false

                if (alreadyTriggered) {
                    return KeyAction.Consume
                }

                if (heldLongEnough) {
                    return if (isSettingsOpen) KeyAction.Consume else KeyAction.OpenSettings
                }

                if (isSettingsOpen) {
                    lastBackAtHomeTimeMs = null
                    return KeyAction.CloseSettings
                }

                if (!isAtHome) {
                    lastBackAtHomeTimeMs = null
                    return KeyAction.NavigateBackInWebView
                }

                val lastHomeBack = lastBackAtHomeTimeMs
                if (lastHomeBack != null && eventTimeMs - lastHomeBack <= doubleBackExitWindowMs) {
                    lastBackAtHomeTimeMs = null
                    KeyAction.ExitApp
                } else {
                    lastBackAtHomeTimeMs = eventTimeMs
                    KeyAction.ShowExitPrompt
                }
            }

            else -> KeyAction.PassThrough
        }
    }

    /**
     * Called by MainActivity's Handler timer after [longPressThresholdMs] while BACK is held down.
     * Ensures long-press opens Settings even on remotes that do not send repeated ACTION_DOWN events.
     */
    fun onBackLongPressTimeout(isSettingsOpen: Boolean): KeyAction {
        if (backDownTimeMs == null || backLongPressTriggered) {
            return KeyAction.Consume
        }
        backLongPressTriggered = true
        return if (isSettingsOpen) KeyAction.Consume else KeyAction.OpenSettings
    }

    fun isBackPressed(): Boolean = backDownTimeMs != null

    fun reset() {
        backDownTimeMs = null
        backLongPressTriggered = false
        lastBackAtHomeTimeMs = null
    }

    companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1

        const val KEYCODE_BACK = 4
        const val KEYCODE_DPAD_UP = 19
        const val KEYCODE_DPAD_DOWN = 20
        const val KEYCODE_DPAD_LEFT = 21
        const val KEYCODE_DPAD_RIGHT = 22
        const val KEYCODE_DPAD_CENTER = 23
        const val KEYCODE_ENTER = 66
        const val KEYCODE_NUMPAD_ENTER = 160

        const val KEYCODE_MENU = 82
        const val KEYCODE_BOOKMARK = 174
        const val KEYCODE_PROG_BLUE = 186

        const val KEYCODE_MEDIA_PLAY_PAUSE = 85
        const val KEYCODE_MEDIA_STOP = 86
        const val KEYCODE_MEDIA_NEXT = 87
        const val KEYCODE_MEDIA_PREVIOUS = 88
        const val KEYCODE_MEDIA_REWIND = 89
        const val KEYCODE_MEDIA_FAST_FORWARD = 90
        const val KEYCODE_MEDIA_PLAY = 126
        const val KEYCODE_MEDIA_PAUSE = 127

        const val DEFAULT_LONG_PRESS_MS = 800L
        const val DEFAULT_DOUBLE_BACK_EXIT_MS = 2000L

        fun isSettingsKey(keyCode: Int): Boolean =
            keyCode == KEYCODE_MENU ||
                keyCode == KEYCODE_BOOKMARK ||
                keyCode == KEYCODE_PROG_BLUE

        fun isDpadKey(keyCode: Int): Boolean =
            keyCode == KEYCODE_DPAD_UP ||
                keyCode == KEYCODE_DPAD_DOWN ||
                keyCode == KEYCODE_DPAD_LEFT ||
                keyCode == KEYCODE_DPAD_RIGHT ||
                keyCode == KEYCODE_DPAD_CENTER ||
                keyCode == KEYCODE_ENTER ||
                keyCode == KEYCODE_NUMPAD_ENTER

        fun isMediaKey(keyCode: Int): Boolean =
            keyCode == KEYCODE_MEDIA_PLAY_PAUSE ||
                keyCode == KEYCODE_MEDIA_STOP ||
                keyCode == KEYCODE_MEDIA_NEXT ||
                keyCode == KEYCODE_MEDIA_PREVIOUS ||
                keyCode == KEYCODE_MEDIA_REWIND ||
                keyCode == KEYCODE_MEDIA_FAST_FORWARD ||
                keyCode == KEYCODE_MEDIA_PLAY ||
                keyCode == KEYCODE_MEDIA_PAUSE

        fun isHomeUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return true
            val hashIndex = url.indexOf('#')
            if (hashIndex == -1) return true
            val fragment = url.substring(hashIndex)
            return fragment == "#" || fragment == "#/" || fragment.startsWith("#/?")
        }
    }
}
