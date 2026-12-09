package com.krishna.piko.catalog

import com.krishna.piko.profile.DeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelSelectorTest {
    @Test
    fun comfortablePhoneGetsTheFourBillionModelAndOptionalSpeech() {
        val selection = ModelSelector.select(profile(availRamMb = 4000, freeStorageMb = 8000))
        assertEquals(Tier.COMFORTABLE, selection.tier)
        assertEquals(ModelCatalog.qwen3_4b.id, selection.llm?.id)
        assertEquals(ModelCatalog.kokoroEn.id, selection.kokoro?.id)
        assertEquals(ModelCatalog.sherpaEn.id, selection.sherpa?.id)
    }

    @Test
    fun twoGigabytesFreeUsesTheSmallerThinkingModelWithoutExtraSpeech() {
        val selection = ModelSelector.select(profile(availRamMb = 2000, freeStorageMb = 4000))
        assertEquals(Tier.TIGHT, selection.tier)
        assertEquals(ModelCatalog.qwen3_1_7b.id, selection.llm?.id)
        assertNull(selection.kokoro)
        assertNull(selection.sherpa)
    }

    @Test
    fun aTighterPhoneFallsBackToQwen25() {
        val selection = ModelSelector.select(profile(availRamMb = 1600, freeStorageMb = 4000))
        assertEquals(ModelCatalog.qwen25_1_5b.id, selection.llm?.id)
        assertEquals(Tier.TIGHT, selection.tier)
    }

    @Test
    fun tooLittleRamDownloadsNothing() {
        val selection = ModelSelector.select(profile(availRamMb = 900, freeStorageMb = 8000))
        assertEquals(Tier.NONE, selection.tier)
        assertNull(selection.llm)
    }

    @Test
    fun tooLittleStorageDownloadsNothing() {
        val selection = ModelSelector.select(profile(availRamMb = 5000, freeStorageMb = 400))
        assertEquals(Tier.NONE, selection.tier)
    }

    private fun profile(availRamMb: Int, freeStorageMb: Long) = DeviceProfile(
        totalRamMb = availRamMb + 2000,
        availRamMb = availRamMb,
        freeStorageMb = freeStorageMb,
        abi = "arm64-v8a",
        lowRamDevice = false,
        vulkan = true,
        onDeviceStt = true,
        androidTts = true,
    )
}
