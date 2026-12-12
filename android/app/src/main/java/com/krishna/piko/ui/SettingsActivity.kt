package com.krishna.piko.ui

import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.krishna.piko.R
import com.krishna.piko.catalog.ModelSelector
import com.krishna.piko.catalog.ModelSpec
import com.krishna.piko.databinding.ActivitySettingsBinding
import com.krishna.piko.download.ModelStore
import com.krishna.piko.memory.AgentMemory
import com.krishna.piko.memory.AppDataCleaner
import com.krishna.piko.profile.DeviceProbe
import com.krishna.piko.service.DownloadBus
import com.krishna.piko.service.DownloadService
import java.io.File
import java.util.Locale
import kotlin.math.abs

class SettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySettingsBinding
    private lateinit var store: ModelStore
    private lateinit var memory: AgentMemory
    private var stopWatch: (() -> Unit)? = null
    private var llm: ModelSpec? = null

    private val gestureDetector by lazy {
        GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    if (e1 == null) return false
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    // Swipe right-to-left closes settings (mirror of the left-to-right open).
                    if (dx < -120 && abs(dx) > abs(dy) * 1.4f && abs(velocityX) > 400) {
                        finish()
                        return true
                    }
                    return false
                }
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = ModelStore(File(filesDir, "models"))
        memory = AgentMemory.default(filesDir)
        llm = ModelSelector.select(DeviceProbe.read(this)).llm

        binding.backButton.setOnClickListener { finish() }
        binding.themeLightChip.setOnClickListener { selectTheme(ThemePrefs.THEME_LIGHT) }
        binding.themeMonoChip.setOnClickListener { selectTheme(ThemePrefs.THEME_MONO) }
        binding.downloadModelButton.setOnClickListener { downloadModel() }
        binding.deleteModelButton.setOnClickListener { confirmDeleteModel() }
        binding.deleteAllDataButton.setOnClickListener { confirmDeleteAllData() }
        refresh()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(R.anim.stay_put, R.anim.slide_out_left)
    }

    override fun onStart() {
        super.onStart()
        stopWatch = DownloadBus.listen { state ->
            runOnUiThread {
                if (state.modelId == llm?.id) {
                    refreshModelButtons(state)
                }
            }
        }
    }

    override fun onStop() {
        stopWatch?.invoke()
        stopWatch = null
        super.onStop()
    }

    private fun refresh() {
        refreshThemeChips()
        refreshModel()
        refreshMemory()
    }

    private fun refreshThemeChips() {
        val current = ThemePrefs.read(this)
        binding.themeLightChip.isSelected = current == ThemePrefs.THEME_LIGHT
        binding.themeMonoChip.isSelected = current == ThemePrefs.THEME_MONO
    }

    private fun selectTheme(theme: String) {
        if (ThemePrefs.read(this) == theme) return
        ThemePrefs.write(this, theme)
        // setDefaultNightMode recreates activities when the mode changes.
        refreshThemeChips()
    }

    private fun refreshModel() {
        val model = llm
        if (model == null) {
            binding.modelStatusText.text = getString(R.string.settings_model_none)
            binding.downloadModelButton.isEnabled = false
            binding.deleteModelButton.isEnabled = false
            return
        }
        val ready = store.isReady(model)
        binding.modelStatusText.text = getString(
            if (ready) R.string.settings_model_ready else R.string.settings_model_missing,
            model.displayName,
        )
        binding.downloadModelButton.isEnabled = !ready && DownloadBus.state?.running != true
        binding.downloadModelButton.text = when {
            ready -> getString(R.string.settings_download_model) + " · done"
            store.hasPartial(model) -> getString(R.string.gate_continue)
            else -> getString(R.string.settings_download_model)
        }
        binding.deleteModelButton.isEnabled = ready || store.hasPartial(model) || store.modelFile(model).exists()
        refreshModelButtons(DownloadBus.state)
    }

    private fun refreshModelButtons(state: DownloadBus.State?) {
        val model = llm ?: return
        if (state != null && state.modelId == model.id && state.running) {
            binding.downloadModelButton.isEnabled = false
            binding.downloadModelButton.text = getString(R.string.settings_download_model) + " · ${state.percent}%"
            binding.deleteModelButton.isEnabled = false
            return
        }
        if (state != null && state.modelId == model.id && !state.running) {
            if (state.error != null) showBanner(state.error)
            refreshModel()
        }
    }

    private fun refreshMemory() {
        val entries = memory.list()
        binding.memoryUsageText.text = getString(
            R.string.settings_memory_usage,
            formatBytes(memory.usageBytes()),
            formatBytes(memory.maxBytes().toLong()),
            entries.size,
        )
        binding.memoryListText.text = if (entries.isEmpty()) {
            getString(R.string.settings_memory_empty)
        } else {
            entries.takeLast(40).joinToString("\n") { "• ${it.text}" }
        }
    }

    private fun downloadModel() {
        val model = llm ?: return
        if (DownloadBus.state?.running == true) return
        if (!NetworkGuard.hasInternet(this)) {
            showBanner(getString(R.string.gate_no_network))
            return
        }
        if (!store.hasSpaceFor(model)) {
            showBanner(getString(R.string.gate_no_space))
            return
        }
        clearBanner()
        binding.downloadModelButton.isEnabled = false
        binding.downloadModelButton.text = "Starting…"
        DownloadService.start(this, model.id)
    }

    private fun confirmDeleteModel() {
        val model = llm ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_delete_model)
            .setMessage(model.displayName)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.settings_delete_model) { _, _ ->
                store.clearCorrupt(model)
                showBanner(getString(R.string.settings_model_deleted))
                refreshModel()
            }
            .show()
    }

    private fun confirmDeleteAllData() {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_delete_all)
            .setMessage(R.string.settings_delete_all_hint)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.settings_delete_all) { _, _ ->
                val message = AppDataCleaner.wipeLocalData(this)
                memory = AgentMemory.default(filesDir)
                showBanner(message)
                refreshMemory()
            }
            .show()
    }

    private fun showBanner(message: String) {
        binding.settingsBanner.visibility = View.VISIBLE
        binding.settingsBanner.text = message
    }

    private fun clearBanner() {
        binding.settingsBanner.visibility = View.GONE
        binding.settingsBanner.text = ""
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        return if (kb < 1024) {
            String.format(Locale.US, "%.0f KB", kb)
        } else {
            String.format(Locale.US, "%.1f MB", kb / 1024.0)
        }
    }
}
