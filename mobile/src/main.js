const hasTauri = Boolean(window.__TAURI__?.core?.invoke);
const invoke = hasTauri ? window.__TAURI__.core.invoke : null;
const listen = hasTauri ? window.__TAURI__.event.listen : null;

const ProductState = {
  INTRO: "intro",
  MODEL_NEEDED: "model_needed",
  DOWNLOADING: "downloading",
  LOADING: "loading",
  READY: "ready",
  LISTENING: "listening",
  CHAT: "chat",
  ERROR: "error",
};

const MAX_ATTACH_BYTES = 20 * 1024 * 1024;
const ALLOWED_MIME = new Set([
  "application/pdf",
  "application/msword",
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  "text/plain",
  "text/markdown",
  "text/csv",
]);

const els = {
  intro: document.getElementById("intro-overlay"),
  gate: document.getElementById("gate-overlay"),
  gateBody: document.getElementById("gate-body"),
  gateProgressWrap: document.getElementById("gate-progress-wrap"),
  gateProgressFill: document.getElementById("gate-progress-fill"),
  gateProgressLabel: document.getElementById("gate-progress-label"),
  gateError: document.getElementById("gate-error"),
  gatePrimary: document.getElementById("gate-primary"),
  gateSecondary: document.getElementById("gate-secondary"),
  permissionBar: document.getElementById("permission-bar"),
  grantPerm: document.getElementById("grant-perm-btn"),
  brand: document.getElementById("brand-wordmark"),
  status: document.getElementById("status-badge"),
  voiceHome: document.getElementById("voice-home"),
  voiceBtn: document.getElementById("voice-btn"),
  voiceHint: document.getElementById("voice-hint"),
  chatLog: document.getElementById("chat-log"),
  textForm: document.getElementById("text-form"),
  prompt: document.getElementById("prompt-input"),
  attachBtn: document.getElementById("attach-btn"),
  attachChip: document.getElementById("attach-chip"),
  fileInput: document.getElementById("file-input"),
  errorBanner: document.getElementById("error-banner"),
  settingsBtn: document.getElementById("settings-btn"),
  tipText: document.getElementById("tip-text"),
};

let state = ProductState.INTRO;
let chatMode = false;
let busy = false;
let listening = false;
let recognition = null;
let pendingAttachment = null;
let capabilities = {
  onDeviceModel: hasTauri,
  remoteBrain: hasTauri,
  speech: Boolean(window.SpeechRecognition || window.webkitSpeechRecognition),
  multimodal: false,
};

function setStatus(text) {
  els.status.textContent = text;
}

function showBanner(message) {
  els.errorBanner.textContent = message;
  els.errorBanner.classList.remove("hidden");
}

function clearBanner() {
  els.errorBanner.textContent = "";
  els.errorBanner.classList.add("hidden");
}

function setGateVisible(visible) {
  els.gate.classList.toggle("hidden", !visible);
  els.gate.setAttribute("aria-hidden", visible ? "false" : "true");
}

function setProgress(percent, label) {
  els.gateProgressWrap.classList.remove("hidden");
  els.gateProgressLabel.classList.remove("hidden");
  els.gateProgressFill.style.width = `${Math.max(0, Math.min(100, percent))}%`;
  els.gateProgressLabel.textContent = label;
}

function hideProgress() {
  els.gateProgressWrap.classList.add("hidden");
  els.gateProgressLabel.classList.add("hidden");
}

function showGateNeeded(error) {
  state = error ? ProductState.ERROR : ProductState.MODEL_NEEDED;
  setGateVisible(true);
  hideProgress();
  els.gateBody.textContent = capabilities.onDeviceModel
    ? "A model that fits this device. Progress stays visible while the download runs."
    : "This web surface can’t host the on-device brain. Use the Android APK for local models, or connect a laptop brain in setup.";
  els.gatePrimary.classList.remove("hidden");
  els.gatePrimary.disabled = !capabilities.onDeviceModel && !capabilities.remoteBrain;
  els.gatePrimary.textContent = error
    ? "Try again"
    : capabilities.onDeviceModel
      ? "Download"
      : "Open setup";
  els.gateSecondary.classList.add("hidden");
  if (error) {
    els.gateError.textContent = error;
    els.gateError.classList.remove("hidden");
    setStatus("Error");
  } else {
    els.gateError.classList.add("hidden");
    setStatus("Ready");
  }
}

function showGateDownloading(percent) {
  state = ProductState.DOWNLOADING;
  setGateVisible(true);
  setProgress(percent, `Downloading · ${percent}%`);
  els.gatePrimary.classList.add("hidden");
  els.gateSecondary.classList.remove("hidden");
  els.gateError.classList.add("hidden");
  setStatus("Downloading");
}

function showGateLoading() {
  state = ProductState.LOADING;
  setGateVisible(true);
  setProgress(35, "Opening the model…");
  els.gatePrimary.classList.add("hidden");
  els.gateSecondary.classList.add("hidden");
  els.gateError.classList.add("hidden");
  setStatus("Loading");
}

function enterReady() {
  state = chatMode ? ProductState.CHAT : ProductState.READY;
  setGateVisible(false);
  setStatus("Ready");
  applyChatMode(chatMode);
}

function applyChatMode(chat) {
  chatMode = chat;
  els.voiceHome.classList.toggle("hidden", chat);
  els.chatLog.classList.toggle("hidden", !chat);
  els.brand.classList.toggle("hidden", chat);
}

function enterChatMode() {
  if (!chatMode) applyChatMode(true);
  if (state === ProductState.READY || state === ProductState.LISTENING) {
    state = ProductState.CHAT;
  }
}

function appendMessage(text, sender) {
  const msg = document.createElement("div");
  msg.className = `message ${sender}`;
  msg.textContent = text;
  els.chatLog.appendChild(msg);
  els.chatLog.scrollTop = els.chatLog.scrollHeight;
}

function mimeAllowed(mime, name) {
  const value = (mime || "").toLowerCase();
  if (value.startsWith("image/")) return true;
  if (ALLOWED_MIME.has(value)) return true;
  const lower = (name || "").toLowerCase();
  return /\.(png|jpe?g|gif|webp|pdf|docx?|pptx?|xlsx?|txt|md|csv)$/.test(lower);
}

function validateAttachment(file) {
  if (!file) return { ok: false, error: "Couldn’t read that file." };
  if (!mimeAllowed(file.type, file.name)) {
    return { ok: false, error: "That file type isn’t supported." };
  }
  if (file.size > MAX_ATTACH_BYTES) {
    return { ok: false, error: "That file is too large (max 20 MB)." };
  }
  return {
    ok: true,
    attachment: {
      name: file.name,
      mime: file.type || "application/octet-stream",
      size: file.size,
      file,
    },
  };
}

async function processTurn(prompt) {
  if (busy) return;
  if (!prompt.trim()) {
    showBanner("Write something first.");
    return;
  }
  if (pendingAttachment && !capabilities.multimodal) {
    showBanner("This brain can’t read files yet. Text and voice only.");
    return;
  }
  busy = true;
  enterChatMode();
  appendMessage(prompt, "user");
  setStatus("Thinking…");
  try {
    if (!hasTauri || !invoke) {
      throw new Error("Inference isn’t available in this browser. Use the Android APK or Tauri app.");
    }
    const response = await invoke("execute_voice_prompt", { prompt });
    appendMessage(response, "piko");
    speakResponse(response);
    setStatus("Ready");
    state = ProductState.CHAT;
  } catch (err) {
    appendMessage(String(err).replace(/^Error:\s*/i, ""), "piko");
    setStatus("Ready");
    state = ProductState.CHAT;
  } finally {
    busy = false;
  }
}

function speakResponse(text) {
  if (!("speechSynthesis" in window)) return;
  window.speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.rate = 1.05;
  window.speechSynthesis.speak(utterance);
}

function setupSpeech() {
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRecognition) {
    capabilities.speech = false;
    els.voiceHint.textContent = "Voice isn’t available here";
    return;
  }
  recognition = new SpeechRecognition();
  recognition.continuous = false;
  recognition.interimResults = false;
  recognition.lang = "en-US";
  recognition.onstart = () => {
    listening = true;
    els.voiceBtn.classList.add("listening");
    els.voiceHint.textContent = "Tap to stop";
    setStatus("Listening");
    state = ProductState.LISTENING;
  };
  recognition.onresult = (event) => {
    const last = event.results[event.results.length - 1];
    if (!last?.isFinal) return;
    const transcript = last[0].transcript.trim();
    if (transcript) processTurn(transcript);
    else showBanner("Nothing came through.");
  };
  recognition.onerror = () => {
    listening = false;
    els.voiceBtn.classList.remove("listening");
    els.voiceHint.textContent = "Tap to listen";
    setStatus("Ready");
    state = chatMode ? ProductState.CHAT : ProductState.READY;
  };
  recognition.onend = () => {
    listening = false;
    els.voiceBtn.classList.remove("listening");
    els.voiceHint.textContent = "Tap to listen";
    if (state === ProductState.LISTENING) {
      state = chatMode ? ProductState.CHAT : ProductState.READY;
      setStatus("Ready");
    }
  };
}

function toggleListening() {
  if (!recognition) {
    showBanner("Voice isn’t available in this WebView.");
    return;
  }
  if (listening) {
    recognition.stop();
    return;
  }
  clearBanner();
  try {
    recognition.start();
  } catch (e) {
    showBanner("Couldn’t start listening.");
  }
}

async function checkModelAndGate() {
  if (!hasTauri) {
    showGateNeeded("On-device download isn’t available in the browser.");
    els.gatePrimary.textContent = "Continue without local model";
    els.gatePrimary.disabled = false;
    els.gatePrimary.onclick = () => {
      showBanner("Chat needs the Android APK or Tauri build.");
      enterReady();
    };
    return;
  }
  try {
    const installed = await invoke("check_model_status");
    if (installed) {
      showGateLoading();
      // Tauri currently uses remote/Ollama brain; local GGUF presence is tracked honestly.
      enterReady();
      return;
    }
    showGateNeeded();
  } catch (e) {
    showGateNeeded(String(e));
  }
}

async function startDownload() {
  if (!hasTauri) {
    window.location.href = "setup.html";
    return;
  }
  showGateDownloading(0);
  try {
    if (listen) {
      await listen("model-download-progress", (event) => {
        const payload = event.payload || {};
        const pct = Math.round(payload.percentage || 0);
        showGateDownloading(pct);
      });
      await listen("model-download-complete", () => {
        showGateLoading();
        enterReady();
      });
    }
    await invoke("start_model_download");
    showGateLoading();
    enterReady();
  } catch (err) {
    showGateNeeded(String(err));
  }
}

function playIntro() {
  state = ProductState.INTRO;
  els.intro.classList.remove("hidden");
  window.setTimeout(() => {
    els.intro.classList.add("fade-out");
    window.setTimeout(() => {
      els.intro.classList.add("hidden");
      els.intro.setAttribute("aria-hidden", "true");
      checkModelAndGate();
    }, 280);
  }, 1100);
}

els.voiceBtn.addEventListener("click", toggleListening);
els.settingsBtn.addEventListener("click", () => {
  window.location.href = "setup.html";
});
els.tipText.textContent = "Open settings for model setup";

els.textForm.addEventListener("submit", (e) => {
  e.preventDefault();
  const text = els.prompt.value.trim();
  if (!text) {
    showBanner("Write something first.");
    return;
  }
  els.prompt.value = "";
  clearBanner();
  processTurn(text);
});

els.prompt.addEventListener("input", () => {
  if (els.prompt.value.trim().length > 0) enterChatMode();
});

els.attachBtn.addEventListener("click", () => els.fileInput.click());
els.attachChip.addEventListener("click", () => {
  pendingAttachment = null;
  els.attachChip.classList.add("hidden");
  clearBanner();
});
els.fileInput.addEventListener("change", () => {
  const file = els.fileInput.files?.[0];
  els.fileInput.value = "";
  const result = validateAttachment(file);
  if (!result.ok) {
    showBanner(result.error);
    return;
  }
  pendingAttachment = result.attachment;
  els.attachChip.textContent = result.attachment.name;
  els.attachChip.classList.remove("hidden");
  if (!capabilities.multimodal) {
    showBanner("This brain can’t read files yet. Text and voice only.");
  } else {
    clearBanner();
  }
});

els.gatePrimary.addEventListener("click", () => {
  if (state === ProductState.MODEL_NEEDED || state === ProductState.ERROR) {
    startDownload();
  }
});

els.gateSecondary.addEventListener("click", () => {
  showBanner("Cancel isn’t wired on this surface yet. Close the app to stop.");
});

els.grantPerm.addEventListener("click", async () => {
  try {
    await navigator.mediaDevices.getUserMedia({ audio: true });
    els.permissionBar.classList.add("hidden");
  } catch {
    showBanner("Microphone permission is needed to listen.");
  }
});

if (navigator.mediaDevices?.getUserMedia) {
  navigator.mediaDevices
    .getUserMedia({ audio: true })
    .then(() => els.permissionBar.classList.add("hidden"))
    .catch(() => els.permissionBar.classList.remove("hidden"));
}

setupSpeech();
playIntro();
