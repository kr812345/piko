package com.krishna.piko.ui

/**
 * Shared product states across Android / Tauri / site.
 * Keep names stable so surfaces stay coherent.
 */
enum class ProductState {
    INTRO,
    MODEL_NEEDED,
    DOWNLOADING,
    LOADING,
    READY,
    LISTENING,
    CHAT,
    ERROR,
}
