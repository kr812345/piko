package com.krishna.piko.ui

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.krishna.piko.BuildConfig
import com.krishna.piko.R
import com.krishna.piko.brain.BrainFlags
import com.krishna.piko.brain.LlamaCppBrain
import com.krishna.piko.brain.LlmProvider
import com.krishna.piko.brain.RemoteLlmProvider
import com.krishna.piko.catalog.ModelSelector
import com.krishna.piko.catalog.ModelSpec
import com.krishna.piko.databinding.ActivityMainBinding
import com.krishna.piko.download.ModelStore
import com.krishna.piko.ear.AndroidStt
import com.krishna.piko.ear.SherpaStt
import com.krishna.piko.ear.SttProvider
import com.krishna.piko.hands.ToolRegistry
import com.krishna.piko.loop.VoiceLoop
import com.krishna.piko.memory.AgentMemory
import com.krishna.piko.memory.ChatHistory
import com.krishna.piko.memory.ChatLibrary
import com.krishna.piko.mouth.AndroidTts
import com.krishna.piko.mouth.KokoroTts
import com.krishna.piko.mouth.TtsProvider
import com.krishna.piko.profile.DeviceProbe
import com.krishna.piko.service.BrainService
import com.krishna.piko.service.DownloadBus
import com.krishna.piko.service.DownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var store: ModelStore
    private val memory by lazy { AgentMemory.default(filesDir) }
    private val chats by lazy { ChatLibrary(filesDir) }
    private var activeChatId: String? = null
    private val hands by lazy { ToolRegistry(this, memory) }
    private val transcript = mutableListOf<ChatHistory.Bubble>()
    private var typingLoader: View? = null
    private var typingAnim: AnimatorSet? = null
    private var selection = ModelSelector.select(
        com.krishna.piko.profile.DeviceProfile(0, 0, 0, "", false, false, false, false),
    )
    private var brain: LlamaCppBrain? = null
    private var connection: ServiceConnection? = null
    private var stt: SttProvider? = null
    private var tts: TtsProvider? = null
    private var stopDownloadWatch: (() -> Unit)? = null
    private var handledDownload = -1
    private var askedToStayAwake = false
    private var productState = ProductState.INTRO
    private var chatMode = false
    private var busy = false
    private var listening = false
    private var listenJob: Job? = null
    private var loadJob: Job? = null
    private var pendingAttachment: Attachment? = null
    private var voiceTapGuardUntil = 0L
    private var introPlayed = false

    private val openDocument = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onAttachmentPicked(uri)
    }

    private val gestureDetector by lazy {
        GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    if (e1 == null) return false
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    // Left-to-right swipe opens settings (button sits on the left).
                    if (dx > 120 && abs(dx) > abs(dy) * 1.4f && abs(velocityX) > 400) {
                        openSettings()
                        return true
                    }
                    return false
                }
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = ModelStore(File(filesDir, "models"))
        selection = ModelSelector.select(DeviceProbe.read(this))
        introPlayed = savedInstanceState?.getBoolean(KEY_INTRO_PLAYED) == true
        chatMode = savedInstanceState?.getBoolean(KEY_CHAT_MODE) == true

        wireUi()
        setupImeInsets()
        restoreChatHistory()
        requestStartupPermissions()

        if (introPlayed) {
            binding.introOverlay.visibility = View.GONE
            binding.homeSurface.visibility = View.VISIBLE
            continueAfterIntro()
        } else {
            playIntro()
        }
    }

    override fun onResume() {
        super.onResume()
        syncChatAfterExternalWipe()
        reloadActiveChat()
        if (!busy) refreshGateForBrainMode()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_INTRO_PLAYED, introPlayed || productState != ProductState.INTRO)
        outState.putBoolean(KEY_CHAT_MODE, chatMode)
    }

    override fun onStart() {
        super.onStart()
        stopDownloadWatch = DownloadBus.listen { state ->
            runOnUiThread { onDownloadState(state) }
        }
    }

    override fun onStop() {
        stopDownloadWatch?.invoke()
        stopDownloadWatch = null
        super.onStop()
    }

    override fun onDestroy() {
        listenJob?.cancel()
        loadJob?.cancel()
        connection?.let { unbindService(it) }
        if (isFinishing) stopService(Intent(this, BrainService::class.java))
        stt?.close()
        tts?.close()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (productState == ProductState.READY || productState == ProductState.CHAT ||
            productState == ProductState.LISTENING
        ) {
            gestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun wireUi() {
        binding.settingsButton.setOnClickListener { openSettings() }
        binding.newChatButton.setOnClickListener { newChat() }
        binding.gateGroqButton.setOnClickListener { openSettings() }
        binding.voiceButton.setOnClickListener { toggleVoice() }
        binding.composerVoiceButton.setOnClickListener { toggleVoice() }
        binding.sendButton.setOnClickListener { sendText() }
        binding.attachButton.setOnClickListener { pickAttachment() }
        binding.attachChip.setOnClickListener { clearAttachment() }
        binding.gatePrimaryButton.setOnClickListener { onGatePrimary() }
        binding.gateSecondaryButton.setOnClickListener { onGateSecondary() }
        binding.promptInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (!s.isNullOrBlank() && s.trim().length >= 1) enterChatMode()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            },
        )
        binding.promptInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.chatScroll.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
        applyChatMode(chatMode)
    }

    /**
     * targetSdk 35 enables edge-to-edge, so adjustResize alone no longer lifts the
     * composer above the IME. Pad homeSurface with IME (and system bar) insets so the
     * weighted chat area shrinks and composerBar stays visible. Overlays are untouched.
     */
    private fun setupImeInsets() {
        val surface = binding.homeSurface
        val baseLeft = surface.paddingLeft
        val baseTop = surface.paddingTop
        val baseRight = surface.paddingRight
        val baseBottom = surface.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(surface) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(
                baseLeft + systemBars.left,
                baseTop + systemBars.top,
                baseRight + systemBars.right,
                baseBottom + maxOf(systemBars.bottom, ime.bottom),
            )
            insets
        }
        ViewCompat.requestApplyInsets(surface)
    }

    private fun playIntro() {
        productState = ProductState.INTRO
        binding.introOverlay.visibility = View.VISIBLE
        binding.homeSurface.visibility = View.INVISIBLE
        binding.gateOverlay.visibility = View.GONE
        binding.introLogo.alpha = 0f
        binding.introLogo.scaleX = 0.92f
        binding.introLogo.scaleY = 0.92f
        binding.introWordmark.alpha = 0f
        binding.introWordmark.translationY = 10f

        val logoFade = ObjectAnimator.ofFloat(binding.introLogo, View.ALPHA, 0f, 1f)
        val logoScaleX = ObjectAnimator.ofFloat(binding.introLogo, View.SCALE_X, 0.92f, 1f)
        val logoScaleY = ObjectAnimator.ofFloat(binding.introLogo, View.SCALE_Y, 0.92f, 1f)
        val wordFade = ObjectAnimator.ofFloat(binding.introWordmark, View.ALPHA, 0f, 1f)
        val wordSlide = ObjectAnimator.ofFloat(binding.introWordmark, View.TRANSLATION_Y, 10f, 0f)
        AnimatorSet().apply {
            playTogether(logoFade, logoScaleX, logoScaleY)
            duration = 520
            interpolator = DecelerateInterpolator()
            start()
        }
        AnimatorSet().apply {
            playTogether(wordFade, wordSlide)
            startDelay = 180
            duration = 480
            interpolator = DecelerateInterpolator()
            start()
        }

        lifecycleScope.launch {
            delay(1180)
            binding.introOverlay.animate()
                .alpha(0f)
                .setDuration(280)
                .withEndAction {
                    binding.introOverlay.visibility = View.GONE
                    binding.introOverlay.alpha = 1f
                    introPlayed = true
                    binding.homeSurface.visibility = View.VISIBLE
                    binding.homeSurface.alpha = 0f
                    binding.homeSurface.animate().alpha(1f).setDuration(260).start()
                    continueAfterIntro()
                }
                .start()
        }
    }

    private fun continueAfterIntro() {
        if (BrainModePrefs.usesGroq(this) && BrainModePrefs.hasKey(this)) {
            enterReady()
            return
        }
        val llm = selection.llm
        when {
            llm == null -> showGateNoModel()
            store.isReady(llm) -> {
                if (brain?.loaded == true) {
                    enterReady()
                } else {
                    autoLoadModel()
                }
            }
            DownloadBus.state?.running == true && DownloadBus.state?.modelId == llm.id -> {
                showGateDownloading(DownloadBus.state?.percent ?: store.partialPercent(llm))
            }
            store.hasPartial(llm) -> showGateNeeded(resume = true)
            else -> showGateNeeded(resume = false)
        }
    }

    private fun showGateNoModel() {
        productState = ProductState.MODEL_NEEDED
        binding.gateOverlay.visibility = View.VISIBLE
        binding.gateBody.text = getString(R.string.gate_no_model)
        binding.gateProgressWrap.visibility = View.GONE
        binding.gateProgressLabel.visibility = View.GONE
        binding.gateError.visibility = View.GONE
        binding.gatePrimaryButton.visibility = View.GONE
        binding.gateSecondaryButton.visibility = View.GONE
        showGateGroq(true)
        setStatus(getString(R.string.status_error))
    }

    private fun showGateNeeded(resume: Boolean, error: String? = null) {
        val llm = selection.llm ?: return showGateNoModel()
        productState = if (error != null) ProductState.ERROR else ProductState.MODEL_NEEDED
        binding.gateOverlay.visibility = View.VISIBLE
        binding.gateBody.text = getString(R.string.gate_body) + "\n\n${llm.displayName}"
        binding.gateProgressWrap.visibility = View.GONE
        binding.gateProgressLabel.visibility = View.GONE
        binding.gatePrimaryButton.visibility = View.VISIBLE
        binding.gatePrimaryButton.isEnabled = true
        binding.gatePrimaryButton.text = when {
            error != null -> getString(R.string.gate_retry)
            resume -> getString(R.string.gate_continue)
            else -> getString(R.string.gate_download)
        }
        binding.gateSecondaryButton.visibility = View.GONE
        showGateGroq(true)
        if (error != null) {
            binding.gateError.visibility = View.VISIBLE
            binding.gateError.text = error
            setStatus(getString(R.string.status_error))
        } else {
            binding.gateError.visibility = View.GONE
            setStatus(getString(R.string.app_name))
        }
        if (resume) {
            updateProgressUi(store.partialPercent(llm), "Paused at ${store.partialPercent(llm)}%")
            binding.gateProgressWrap.visibility = View.VISIBLE
            binding.gateProgressLabel.visibility = View.VISIBLE
        }
    }

    private fun showGateDownloading(percent: Int) {
        productState = ProductState.DOWNLOADING
        binding.gateOverlay.visibility = View.VISIBLE
        binding.gateBody.text = getString(R.string.gate_body)
        binding.gatePrimaryButton.visibility = View.GONE
        binding.gateSecondaryButton.visibility = View.VISIBLE
        binding.gateSecondaryButton.text = getString(R.string.gate_cancel)
        showGateGroq(false)
        binding.gateError.visibility = View.GONE
        updateProgressUi(percent, getString(R.string.status_downloading) + " · $percent%")
        setStatus(getString(R.string.status_downloading))
    }

    private fun showGateLoading() {
        productState = ProductState.LOADING
        binding.gateOverlay.visibility = View.VISIBLE
        binding.gateBody.text = getString(R.string.gate_loading)
        binding.gateProgressWrap.visibility = View.VISIBLE
        binding.gateProgressLabel.visibility = View.VISIBLE
        binding.gateProgressLabel.text = getString(R.string.gate_loading)
        binding.gateProgressFill.layoutParams = binding.gateProgressFill.layoutParams.apply {
            width = (binding.gateProgressWrap.width.coerceAtLeast(1) * 0.35).toInt()
        }
        binding.gatePrimaryButton.visibility = View.GONE
        binding.gateSecondaryButton.visibility = View.GONE
        binding.gateError.visibility = View.GONE
        showGateGroq(false)
        setStatus(getString(R.string.status_loading))
    }

    private fun showGateLoadError(message: String) {
        productState = ProductState.ERROR
        binding.gateOverlay.visibility = View.VISIBLE
        binding.gateBody.text = getString(R.string.gate_loading)
        binding.gateProgressWrap.visibility = View.GONE
        binding.gateProgressLabel.visibility = View.GONE
        binding.gateError.visibility = View.VISIBLE
        binding.gateError.text = message
        binding.gatePrimaryButton.visibility = View.VISIBLE
        binding.gatePrimaryButton.isEnabled = true
        binding.gatePrimaryButton.text = getString(R.string.gate_load_retry)
        binding.gateSecondaryButton.visibility = View.GONE
        showGateGroq(false)
        setStatus(getString(R.string.status_error))
    }

    private fun showGateGroq(show: Boolean) {
        binding.gateGroqButton.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun updateProgressUi(percent: Int, label: String) {
        binding.gateProgressWrap.visibility = View.VISIBLE
        binding.gateProgressLabel.visibility = View.VISIBLE
        binding.gateProgressLabel.text = label
        binding.gateProgressWrap.post {
            val track = binding.gateProgressWrap.width.coerceAtLeast(1)
            val fill = ((percent.coerceIn(0, 100) / 100f) * track).toInt()
            val params = binding.gateProgressFill.layoutParams
            params.width = fill.coerceAtLeast(if (percent > 0) 8 else 0)
            binding.gateProgressFill.layoutParams = params
        }
    }

    private fun onGatePrimary() {
        when (productState) {
            ProductState.MODEL_NEEDED, ProductState.ERROR -> {
                if (binding.gatePrimaryButton.text == getString(R.string.gate_load_retry)) {
                    autoLoadModel()
                } else {
                    startBrainDownload()
                }
            }
            else -> Unit
        }
    }

    private fun onGateSecondary() {
        if (productState == ProductState.DOWNLOADING) {
            DownloadService.cancel(this)
        }
    }

    private fun startBrainDownload() {
        val llm = selection.llm ?: return showGateNoModel()
        if (DownloadBus.state?.running == true) {
            showGateDownloading(DownloadBus.state?.percent ?: 0)
            return
        }
        if (!NetworkGuard.hasInternet(this)) {
            showGateNeeded(resume = store.hasPartial(llm), error = getString(R.string.gate_no_network))
            return
        }
        if (!store.hasSpaceFor(llm)) {
            showGateNeeded(resume = store.hasPartial(llm), error = getString(R.string.gate_no_space))
            return
        }
        askToStayAwake()
        showGateDownloading(store.partialPercent(llm))
        DownloadService.start(this, llm.id)
    }

    private fun onDownloadState(state: DownloadBus.State) {
        val llm = selection.llm ?: return
        if (state.modelId != llm.id &&
            state.modelId != selection.sherpa?.id &&
            state.modelId != selection.kokoro?.id
        ) {
            return
        }
        if (state.modelId != llm.id) return

        if (state.running) {
            showGateDownloading(state.percent)
            return
        }
        if (state.generation == handledDownload) return
        handledDownload = state.generation

        when {
            state.cancelled -> {
                showGateNeeded(resume = store.hasPartial(llm), error = state.error)
            }
            state.error != null -> {
                showGateNeeded(resume = store.hasPartial(llm), error = state.error)
            }
            store.isReady(llm) -> autoLoadModel()
            else -> showGateNeeded(resume = store.hasPartial(llm), error = getString(R.string.err_generic))
        }
    }

    private fun autoLoadModel() {
        val llm = selection.llm ?: return showGateNoModel()
        if (!store.isReady(llm)) {
            showGateNeeded(resume = store.hasPartial(llm))
            return
        }
        if (busy && productState == ProductState.LOADING) return
        showGateLoading()
        busy = true
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            try {
                ensureBrainBound()
                val loaded = brain ?: error(getString(R.string.err_brain_missing))
                loaded.load(store.modelFile(llm).absolutePath, threads())
                if (!isActive) return@launch
                refreshSpeech()
                busy = false
                enterReady()
            } catch (error: Exception) {
                busy = false
                val message = calm(error.message) ?: getString(R.string.err_generic)
                if (message.contains("did not load", ignoreCase = true) ||
                    message.contains("corrupt", ignoreCase = true)
                ) {
                    store.clearCorrupt(llm)
                    showGateNeeded(resume = false, error = message)
                } else {
                    showGateLoadError(message)
                }
            }
        }
    }

    private suspend fun ensureBrainBound() {
        if (brain != null && connection != null) return
        suspendCancellableCoroutine { cont ->
            connection = BrainService.bind(this) { loaded ->
                brain = loaded
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    private fun enterReady() {
        productState = if (chatMode) ProductState.CHAT else ProductState.READY
        binding.gateOverlay.visibility = View.GONE
        binding.homeSurface.visibility = View.VISIBLE
        applyChatMode(chatMode)
        setStatus(getString(R.string.app_name))
        clearBanner()
    }

    private fun enterChatMode() {
        if (chatMode) return
        chatMode = true
        if (productState == ProductState.READY || productState == ProductState.LISTENING) {
            productState = ProductState.CHAT
        }
        applyChatMode(true)
    }

    private fun applyChatMode(chat: Boolean) {
        binding.brandWordmark.visibility = View.VISIBLE
        binding.voiceHome.visibility = if (chat) View.GONE else View.VISIBLE
        binding.chatLayer.visibility = if (chat) View.VISIBLE else View.GONE
    }

    private fun restoreChatHistory() {
        reloadActiveChat()
    }

    private fun reloadActiveChat() {
        val id = ensureActiveChat()
        if (id == activeChatId) return
        activeChatId = id
        val saved = chats.load(id)
        hideTypingLoader()
        transcript.clear()
        binding.chatLog.removeAllViews()
        if (saved.isEmpty()) {
            chatMode = false
            if (productState == ProductState.CHAT) productState = ProductState.READY
            applyChatMode(false)
            return
        }
        transcript.addAll(saved)
        for (bubble in saved) {
            addBubbleView(bubble.role, bubble.text)
        }
        chatMode = true
        applyChatMode(true)
        binding.chatScroll.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun ensureActiveChat(): String {
        val current = ChatPrefs.read(this)
        val known = chats.summaries()
        if (current != null && known.any { it.id == current }) return current
        val id = known.firstOrNull()?.id ?: chats.create().id
        ChatPrefs.write(this, id)
        return id
    }

    private fun newChat() {
        if (busy || listening) {
            showBanner(getString(R.string.err_chat_busy))
            return
        }
        ChatPrefs.startNew(this)
        activeChatId = null
        reloadActiveChat()
    }

    /** After Settings → Delete all local data, drop in-memory chat if the file is gone. */
    private fun syncChatAfterExternalWipe() {
        val id = ChatPrefs.read(this)
        val stillThere = id != null && chats.summaries().any { it.id == id }
        if (stillThere) return
        if (transcript.isEmpty() && binding.chatLog.childCount == 0) return
        hideTypingLoader()
        transcript.clear()
        binding.chatLog.removeAllViews()
        activeChatId = null
        chatMode = false
        if (productState == ProductState.CHAT || productState == ProductState.READY ||
            productState == ProductState.LISTENING
        ) {
            if (productState != ProductState.LISTENING) {
                productState = ProductState.READY
            }
            applyChatMode(false)
        }
    }

    private fun refreshGateForBrainMode() {
        if (binding.introOverlay.visibility == View.VISIBLE) return
        val groqReady = BrainModePrefs.usesGroq(this) && BrainModePrefs.hasKey(this)
        if (groqReady) {
            if (binding.gateOverlay.visibility == View.VISIBLE &&
                productState != ProductState.DOWNLOADING &&
                productState != ProductState.LOADING
            ) {
                enterReady()
            }
            return
        }
        if (brain?.loaded == true) return
        if (productState == ProductState.READY || productState == ProductState.CHAT) {
            continueAfterIntro()
        }
    }

    private fun toggleVoice() {
        val now = System.currentTimeMillis()
        if (now < voiceTapGuardUntil) return
        voiceTapGuardUntil = now + 350

        if (listening) {
            listenJob?.cancel()
            listenJob = null
            listening = false
            setListeningUi(false)
            if (productState == ProductState.LISTENING) {
                productState = if (chatMode) ProductState.CHAT else ProductState.READY
            }
            setStatus(getString(R.string.app_name))
            return
        }

        if (busy || productState == ProductState.LOADING || productState == ProductState.DOWNLOADING) return
        if (brain?.loaded != true && !(BuildConfig.DEBUG && BrainFlags.USE_REMOTE)) {
            showBanner(getString(R.string.err_brain_missing))
            return
        }
        if (!hasMicPermission()) {
            requestStartupPermissions()
            showBanner(getString(R.string.err_mic_permission))
            return
        }

        listening = true
        productState = ProductState.LISTENING
        setListeningUi(true)
        setStatus(getString(R.string.status_listening))
        listenJob = lifecycleScope.launch {
            try {
                refreshSpeech()
                val heard = stt?.listen().orEmpty()
                if (!listening) return@launch
                listening = false
                setListeningUi(false)
                if (heard.isBlank()) {
                    productState = if (chatMode) ProductState.CHAT else ProductState.READY
                    setStatus(getString(R.string.app_name))
                    showBanner(getString(R.string.err_listen_empty))
                } else {
                    clearBanner()
                    ask(heard, speak = true)
                }
            } catch (error: SecurityException) {
                listening = false
                setListeningUi(false)
                productState = if (chatMode) ProductState.CHAT else ProductState.READY
                setStatus(getString(R.string.app_name))
                showBanner(getString(R.string.err_mic_permission))
            } catch (_: CancellationException) {
                listening = false
                setListeningUi(false)
                productState = if (chatMode) ProductState.CHAT else ProductState.READY
                setStatus(getString(R.string.app_name))
            } catch (error: Exception) {
                listening = false
                setListeningUi(false)
                productState = if (chatMode) ProductState.CHAT else ProductState.READY
                setStatus(getString(R.string.app_name))
                showBanner(calm(error.message) ?: getString(R.string.err_generic))
            }
        }
    }

    private fun setListeningUi(on: Boolean) {
        binding.voiceButton.setBackgroundResource(
            if (on) R.drawable.bg_voice_button_listening else R.drawable.bg_voice_button,
        )
        binding.voiceHint.text = getString(if (on) R.string.voice_tap_stop else R.string.voice_tap_hint)
        binding.voiceHalo.animate().alpha(if (on) 0.22f else 0f).setDuration(180).start()
        binding.composerVoiceButton.setBackgroundResource(
            if (on) R.drawable.bg_composer_mic_listening else R.drawable.bg_icon_button,
        )
        binding.composerVoiceButton.setImageResource(
            if (on) R.drawable.ic_mic_coral else R.drawable.ic_mic_ink,
        )
        binding.composerVoiceButton.contentDescription =
            getString(if (on) R.string.voice_tap_stop else R.string.voice_transcribe)
    }

    private fun sendText() {
        val text = binding.promptInput.text?.toString().orEmpty().trim()
        if (text.isEmpty()) {
            showBanner(getString(R.string.err_empty_message))
            return
        }
        val attachment = pendingAttachment
        if (attachment != null && !AttachmentValidator.multimodalSupported()) {
            showBanner(getString(R.string.err_multimodal))
            return
        }
        clearBanner()
        enterChatMode()
        binding.promptInput.setText("")
        ask(text, speak = false)
    }

    private fun ask(text: String, speak: Boolean) {
        if (busy) return
        busy = true
        enterChatMode()
        appendBubble("you", text)
        showTypingLoader()
        setStatus(getString(R.string.app_name))
        lifecycleScope.launch {
            var started: Long? = null
            try {
                val provider = provider() ?: run {
                    hideTypingLoader()
                    val missing = if (BrainModePrefs.usesGroq(this@MainActivity)) {
                        R.string.err_groq_key
                    } else {
                        R.string.err_brain_missing
                    }
                    showBanner(getString(missing))
                    return@launch
                }
                if (speak) refreshSpeech()
                val prior = transcript.dropLast(1).map { it.role to it.text }
                started = System.nanoTime()
                val reply = VoiceLoop(provider, hands).turn(text, prior = prior)
                hideTypingLoader()
                appendBubble("piko", reply, formatElapsed(System.nanoTime() - started))
                if (speak) {
                    setStatus(getString(R.string.status_speaking))
                    refreshSpeech()
                    tts?.speak(reply)
                }
                setStatus(getString(R.string.app_name))
                productState = ProductState.CHAT
                if (reply.contains("modify system settings", ignoreCase = true)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
                }
            } catch (error: Exception) {
                hideTypingLoader()
                val caption = started?.let { formatElapsed(System.nanoTime() - it) }
                appendBubble("piko", calm(error.message) ?: getString(R.string.err_generic), caption)
                setStatus(getString(R.string.app_name))
                productState = ProductState.CHAT
            } finally {
                busy = false
            }
        }
    }

    private fun pickAttachment() {
        openDocument.launch(
            arrayOf(
                "image/*",
                "application/pdf",
                "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "text/plain",
                "text/markdown",
                "text/csv",
            ),
        )
    }

    private fun onAttachmentPicked(uri: Uri) {
        val result = AttachmentValidator.read(this, uri)
        result.fold(
            onSuccess = { attachment ->
                if (!AttachmentValidator.multimodalSupported()) {
                    pendingAttachment = attachment
                    binding.attachChip.visibility = View.VISIBLE
                    binding.attachChip.text = attachment.displayName
                    showBanner(getString(R.string.err_multimodal))
                    return
                }
                pendingAttachment = attachment
                binding.attachChip.visibility = View.VISIBLE
                binding.attachChip.text = attachment.displayName
                clearBanner()
            },
            onFailure = { error ->
                val message = when (error.message) {
                    "type" -> getString(R.string.err_attach_type)
                    "size" -> getString(R.string.err_attach_size)
                    "permission" -> getString(R.string.err_storage_permission)
                    else -> getString(R.string.err_attach_read)
                }
                showBanner(message)
            },
        )
    }

    private fun clearAttachment() {
        pendingAttachment = null
        binding.attachChip.visibility = View.GONE
        clearBanner()
    }

    private fun provider(): LlmProvider? {
        if (BuildConfig.DEBUG && BrainFlags.USE_REMOTE) {
            return RemoteLlmProvider(BrainFlags.REMOTE_ENDPOINT, BrainFlags.REMOTE_MODEL)
        }
        if (BrainModePrefs.usesGroq(this)) {
            val key = BrainModePrefs.apiKey(this)
            if (key.isEmpty()) return null
            return RemoteLlmProvider(
                endpoint = BrainModePrefs.GROQ_ENDPOINT,
                model = BrainModePrefs.GROQ_MODEL,
                apiKey = key,
            )
        }
        val local = brain
        return if (local != null && local.loaded) local else null
    }

    private fun refreshSpeech() {
        if (stt == null) {
            val sherpa = selection.sherpa
            stt = if (sherpa != null && store.isReady(sherpa)) {
                try {
                    SherpaStt(store.extractDir(sherpa))
                } catch (_: Exception) {
                    AndroidStt(this)
                }
            } else {
                AndroidStt(this)
            }
        }
        if (tts == null) {
            val kokoro = selection.kokoro
            tts = if (kokoro != null && store.isReady(kokoro)) {
                try {
                    KokoroTts(store.extractDir(kokoro))
                } catch (_: Exception) {
                    AndroidTts(this)
                }
            } else {
                AndroidTts(this)
            }
        }
    }

    private fun formatElapsed(nanos: Long): String {
        val seconds = nanos / 1_000_000_000.0
        return if (seconds < 10.0) {
            String.format(Locale.US, "%.1f s", seconds)
        } else {
            String.format(Locale.US, "%.0f s", seconds)
        }
    }

    private fun appendBubble(who: String, text: String, caption: String? = null) {
        val bubble = ChatHistory.Bubble(
            role = who,
            text = text,
            timestamp = System.currentTimeMillis(),
        )
        transcript.add(bubble)
        val id = activeChatId ?: ensureActiveChat().also { activeChatId = it }
        chats.save(id, transcript)
        addBubbleView(who, text, caption)
        binding.chatScroll.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun addBubbleView(who: String, text: String, caption: String? = null) {
        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (who == "you") R.color.on_accent else R.color.ink,
                ),
            )
            setBackgroundResource(if (who == "you") R.drawable.bg_bubble_user else R.drawable.bg_bubble_bot)
            typeface = ResourcesCompat.getFont(this@MainActivity, R.font.dm_sans) ?: Typeface.SANS_SERIF
            textSize = 15f
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = if (caption == null) {
                chatRowParams(who == "you")
            } else {
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            elevation = if (who == "you") 0f else 2f
        }
        if (caption == null) {
            binding.chatLog.addView(bubble)
            return
        }
        val captionView = TextView(this).apply {
            this.text = caption
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink))
            alpha = 0.55f
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = chatRowParams(who == "you")
            addView(bubble)
            addView(captionView)
        }
        binding.chatLog.addView(row)
    }

    private fun showTypingLoader() {
        hideTypingLoader()
        val loader = LayoutInflater.from(this).inflate(R.layout.view_typing_loader, binding.chatLog, false)
        loader.layoutParams = chatRowParams(outgoing = false).apply {
            topMargin = dp(6)
            marginEnd = dp(72)
        }
        binding.chatLog.addView(loader)
        typingLoader = loader
        val d1 = loader.findViewById<View>(R.id.dot1)
        val d2 = loader.findViewById<View>(R.id.dot2)
        val d3 = loader.findViewById<View>(R.id.dot3)
        val thinkingLabel = loader.findViewById<View>(R.id.thinkingLabel)
        fun pulse(view: View, delayMs: Long): ObjectAnimator {
            return ObjectAnimator.ofFloat(view, View.ALPHA, 0.28f, 1f, 0.28f).apply {
                duration = 900
                startDelay = delayMs
                repeatCount = ObjectAnimator.INFINITE
                interpolator = DecelerateInterpolator()
            }
        }
        typingAnim = AnimatorSet().apply {
            playTogether(pulse(d1, 0), pulse(d2, 160), pulse(d3, 320), pulse(thinkingLabel, 0))
            start()
        }
        binding.chatScroll.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun hideTypingLoader() {
        typingAnim?.cancel()
        typingAnim = null
        typingLoader?.let { binding.chatLog.removeView(it) }
        typingLoader = null
    }

    private fun chatRowParams(outgoing: Boolean): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = if (outgoing) Gravity.END else Gravity.START
            topMargin = dp(8)
            marginStart = if (outgoing) dp(48) else 0
            marginEnd = if (outgoing) 0 else dp(48)
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
        overridePendingTransition(R.anim.slide_in_left, R.anim.stay_put)
    }

    private fun askToStayAwake() {
        if (askedToStayAwake || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val power = getSystemService(PowerManager::class.java)
        if (power.isIgnoringBatteryOptimizations(packageName)) return
        askedToStayAwake = true
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName"),
                ),
            )
        } catch (_: Exception) {
        }
    }

    /** Status chip removed; listening/speaking feedback lives on mic UI + errorBanner. */
    private fun setStatus(@Suppress("UNUSED_PARAMETER") pill: String) = Unit

    private fun showBanner(message: String) {
        binding.errorBanner.visibility = View.VISIBLE
        binding.errorBanner.text = message
    }

    private fun clearBanner() {
        binding.errorBanner.visibility = View.GONE
        binding.errorBanner.text = ""
    }

    private fun calm(raw: String?): String? {
        val message = raw?.trim().orEmpty()
        if (message.isBlank()) return null
        if (message.length > 160) return message.take(157) + "…"
        return message
    }

    private fun threads(): Int {
        return (Runtime.getRuntime().availableProcessors() - 1).coerceIn(2, 4)
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requestStartupPermissions() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1)
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val KEY_INTRO_PLAYED = "intro_played"
        private const val KEY_CHAT_MODE = "chat_mode"
    }
}
