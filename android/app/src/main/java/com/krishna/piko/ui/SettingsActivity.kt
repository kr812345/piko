package com.krishna.piko.ui

import android.os.Bundle
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.PopupMenu
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.krishna.piko.R
import com.krishna.piko.catalog.ModelSelector
import com.krishna.piko.catalog.ModelSpec
import com.krishna.piko.databinding.ActivitySettingsBinding
import com.krishna.piko.databinding.ItemSavedChatBinding
import com.krishna.piko.download.ModelStore
import com.krishna.piko.memory.AgentMemory
import com.krishna.piko.memory.AppDataCleaner
import com.krishna.piko.memory.ChatLibrary
import com.krishna.piko.profile.DeviceProbe
import com.krishna.piko.service.DownloadBus
import com.krishna.piko.service.DownloadService
import java.io.File
import java.text.DateFormat
import java.util.Date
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
        binding.brainDeviceChip.setOnClickListener { selectBrain(BrainModePrefs.MODE_DEVICE) }
        binding.brainGroqChip.setOnClickListener { selectBrain(BrainModePrefs.MODE_GROQ) }
        binding.newChatButton.setOnClickListener {
            saveGroqKey()
            ChatPrefs.startNew(this)
            finish()
        }
        binding.downloadModelButton.setOnClickListener { downloadModel() }
        binding.deleteModelButton.setOnClickListener { confirmDeleteModel() }
        binding.deleteAllDataButton.setOnClickListener { confirmDeleteAllData() }
        refresh()
    }

    override fun onPause() {
        saveGroqKey()
        super.onPause()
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
        refreshBrain()
        refreshChats()
        refreshModel()
        refreshMemory()
    }

    private fun refreshBrain() {
        val groq = BrainModePrefs.usesGroq(this)
        binding.brainDeviceChip.isSelected = !groq
        binding.brainGroqChip.isSelected = groq
        binding.groqKeyBlock.visibility = if (groq) View.VISIBLE else View.GONE
        val key = BrainModePrefs.apiKey(this)
        if (binding.groqKeyInput.text.toString() != key) {
            binding.groqKeyInput.setText(key)
        }
    }

    private fun selectBrain(mode: String) {
        saveGroqKey()
        BrainModePrefs.writeMode(this, mode)
        refreshBrain()
    }

    private fun saveGroqKey() {
        BrainModePrefs.writeKey(this, binding.groqKeyInput.text?.toString().orEmpty())
    }

    private fun refreshChats() {
        val library = ChatLibrary(filesDir)
        val active = ChatPrefs.read(this)
        val chats = library.summaries()
        binding.chatList.removeAllViews()
        if (chats.isEmpty()) {
            binding.chatList.addView(emptyChatsLabel())
            return
        }
        val inflater = LayoutInflater.from(this)
        val whenFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        for (chat in chats) {
            val row = ItemSavedChatBinding.inflate(inflater, binding.chatList, false)
            row.chatTitle.text = chat.title
            val whenText = if (chat.updatedAt > 0L) whenFormat.format(Date(chat.updatedAt)) else ""
            row.chatMeta.text = if (chat.id == active) {
                getString(R.string.settings_chat_current) + if (whenText.isEmpty()) "" else " · $whenText"
            } else {
                whenText
            }
            row.root.setOnClickListener {
                ChatPrefs.write(this, chat.id)
                finish()
            }
            row.chatMenu.setOnClickListener { showChatMenu(it, library, chat) }
            binding.chatList.addView(row.root)
        }
    }

    private fun emptyChatsLabel(): View {
        return android.widget.TextView(this).apply {
            text = getString(R.string.settings_chats_empty)
            setTextColor(getColor(R.color.muted))
            textSize = 15f
            setPadding(0, dp(12), 0, 0)
        }
    }

    private fun showChatMenu(anchor: View, library: ChatLibrary, chat: ChatLibrary.Summary) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, getString(R.string.settings_delete_chat))
        menu.setOnMenuItemClickListener {
            confirmDeleteChat(library, chat)
            true
        }
        menu.show()
    }

    private fun confirmDeleteChat(library: ChatLibrary, chat: ChatLibrary.Summary) {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_delete_chat)
            .setMessage(getString(R.string.settings_delete_chat_body) + "\n\n" + chat.title)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.settings_delete_chat) { _, _ ->
                val wasActive = ChatPrefs.read(this) == chat.id
                library.delete(chat.id)
                if (wasActive) {
                    val next = library.summaries().firstOrNull()?.id ?: library.create().id
                    ChatPrefs.write(this, next)
                }
                refreshChats()
            }
            .show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
                refreshBrain()
                refreshChats()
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
