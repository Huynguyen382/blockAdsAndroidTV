package com.blockadstv.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import androidx.appcompat.widget.SwitchCompat
import com.blockadstv.R
import com.blockadstv.data.SettingsRepository
import com.blockadstv.model.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Dark 10-foot TV-friendly native settings overlay powered by Jetpack DataStore.
 * Every control is D-Pad focusable with high-contrast selector highlight.
 */
class SettingsDialog(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val onClearCacheAndCookies: () -> Unit,
    private val onDismissed: (() -> Unit)? = null
) {
    private var dialog: AlertDialog? = null
    private var observeJob: Job? = null
    private var isUpdatingUi = false

    val isShowing: Boolean
        get() = dialog?.isShowing == true

    fun show() {
        if (isShowing) return

        val view = LayoutInflater.from(context).inflate(R.layout.dialog_settings, null)

        val switchAdBlock = view.findViewById<SwitchCompat>(R.id.switch_adblock)
        val switchSponsorBlock = view.findViewById<SwitchCompat>(R.id.switch_sponsorblock)
        val switchToast = view.findViewById<SwitchCompat>(R.id.switch_toast)

        val categoryCheckboxes = linkedMapOf(
            AppSettings.CATEGORY_SPONSOR to view.findViewById<CheckBox>(R.id.cb_sb_sponsor),
            AppSettings.CATEGORY_INTRO to view.findViewById<CheckBox>(R.id.cb_sb_intro),
            AppSettings.CATEGORY_OUTRO to view.findViewById<CheckBox>(R.id.cb_sb_outro),
            AppSettings.CATEGORY_SELFPROMO to view.findViewById<CheckBox>(R.id.cb_sb_selfpromo),
            AppSettings.CATEGORY_INTERACTION to view.findViewById<CheckBox>(R.id.cb_sb_interaction),
            AppSettings.CATEGORY_MUSIC_OFFTOPIC to view.findViewById<CheckBox>(R.id.cb_sb_music_offtopic)
        )

        val btnClearCache = view.findViewById<Button>(R.id.btn_clear_cache)
        val btnClose = view.findViewById<Button>(R.id.btn_close_settings)

        switchAdBlock.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingUi) {
                scope.launch { settingsRepository.setAdBlockEnabled(isChecked) }
            }
        }

        switchSponsorBlock.setOnCheckedChangeListener { _, isChecked ->
            categoryCheckboxes.values.forEach { it.isEnabled = isChecked }
            if (!isUpdatingUi) {
                scope.launch { settingsRepository.setSponsorBlockEnabled(isChecked) }
            }
        }

        switchToast.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingUi) {
                scope.launch { settingsRepository.setToastEnabled(isChecked) }
            }
        }

        categoryCheckboxes.forEach { (category, checkBox) ->
            checkBox.setOnCheckedChangeListener { _, isChecked ->
                if (!isUpdatingUi) {
                    scope.launch { settingsRepository.setCategoryEnabled(category, isChecked) }
                }
            }
        }

        btnClearCache.setOnClickListener {
            onClearCacheAndCookies()
            dismiss()
        }

        btnClose.setOnClickListener {
            dismiss()
        }

        val alertDialog = AlertDialog.Builder(context)
            .setView(view)
            .setCancelable(true)
            .create()

        alertDialog.setOnDismissListener {
            observeJob?.cancel()
            observeJob = null
            dialog = null
            onDismissed?.invoke()
        }

        dialog = alertDialog
        alertDialog.show()

        // Make dialog window transparent around rounded card and comfortably sized for TV
        alertDialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val maxWidthPx = (context.resources.displayMetrics.widthPixels * 0.62f).toInt()
                .coerceAtLeast((520 * context.resources.displayMetrics.density).toInt())
                .coerceAtMost((760 * context.resources.displayMetrics.density).toInt())
            window.setLayout(maxWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        // Observe live DataStore settings and reflect them in UI
        observeJob = scope.launch(Dispatchers.Main) {
            settingsRepository.settingsFlow.collectLatest { settings ->
                isUpdatingUi = true
                switchAdBlock.isChecked = settings.adBlockEnabled
                switchSponsorBlock.isChecked = settings.sponsorBlockEnabled
                switchToast.isChecked = settings.toastEnabled
                categoryCheckboxes.forEach { (category, checkBox) ->
                    checkBox.isChecked = category in settings.sbCategories
                    checkBox.isEnabled = settings.sponsorBlockEnabled
                }
                isUpdatingUi = false
            }
        }

        // Ensure first item receives D-Pad focus immediately
        switchAdBlock.post { switchAdBlock.requestFocus() }
    }

    fun dismiss() {
        dialog?.dismiss()
    }

    companion object {
        fun show(
            context: Context,
            scope: CoroutineScope,
            settingsRepository: SettingsRepository,
            onClearCacheAndCookies: () -> Unit,
            onDismissed: (() -> Unit)? = null
        ): SettingsDialog {
            return SettingsDialog(
                context = context,
                scope = scope,
                settingsRepository = settingsRepository,
                onClearCacheAndCookies = onClearCacheAndCookies,
                onDismissed = onDismissed
            ).also { it.show() }
        }
    }
}
