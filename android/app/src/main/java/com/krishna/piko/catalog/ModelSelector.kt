package com.krishna.piko.catalog

import com.krishna.piko.profile.DeviceProfile

enum class Tier {
    NONE,
    TIGHT,
    COMFORTABLE,
}

data class Selection(
    val tier: Tier,
    val llm: ModelSpec?,
    val kokoro: ModelSpec?,
    val sherpa: ModelSpec?,
    val summary: String,
)

object ModelSelector {
    private val supportedAbi = setOf("arm64-v8a", "x86_64")
    private const val storageCushionMb = 300L

    fun select(profile: DeviceProfile): Selection {
        if (profile.abi !in supportedAbi) {
            return none(profile, "This build runs on arm64 and x86_64. This device is ${profile.abi}.")
        }

        val comfortable = candidate(profile, ModelCatalog.qwen3_4b, minimumAvailMb = 3500)
        val mid = candidate(profile, ModelCatalog.qwen3_1_7b, minimumAvailMb = 0)
        val small = candidate(profile, ModelCatalog.qwen25_1_5b, minimumAvailMb = 0)
        val llm = when {
            profile.lowRamDevice -> mid ?: small
            comfortable != null -> comfortable
            else -> mid ?: small
        }
        if (llm == null) {
            return none(
                profile,
                "No tool-calling model fits. Free RAM is ${profile.availRamMb} MB and free storage is ${profile.freeStorageMb} MB.",
            )
        }

        val tier = if (llm.id == ModelCatalog.qwen3_4b.id) Tier.COMFORTABLE else Tier.TIGHT
        val leftoverRam = profile.availRamMb - llm.runtimeRamMb
        val storageAfterBrain = profile.freeStorageMb - (llm.fileBytes / (1024 * 1024))
        val kokoro = if (tier == Tier.COMFORTABLE && speechFits(ModelCatalog.kokoroEn, leftoverRam, storageAfterBrain)) {
            ModelCatalog.kokoroEn
        } else {
            null
        }
        val sherpa = if (tier == Tier.COMFORTABLE && speechFits(ModelCatalog.sherpaEn, leftoverRam, storageAfterBrain)) {
            ModelCatalog.sherpaEn
        } else {
            null
        }
        return Selection(
            tier = tier,
            llm = llm,
            kokoro = kokoro,
            sherpa = sherpa,
            summary = describe(profile, tier, llm, kokoro, sherpa),
        )
    }

    private fun candidate(profile: DeviceProfile, model: ModelSpec, minimumAvailMb: Int): ModelSpec? {
        if (!model.supportsTools) return null
        if (profile.availRamMb < minimumAvailMb) return null
        if (model.runtimeRamMb > profile.availRamMb * 4 / 5) return null
        if (!fileFits(model.fileBytes, profile.freeStorageMb)) return null
        return model
    }

    private fun speechFits(model: ModelSpec, leftoverRamMb: Int, storageAfterBrainMb: Long): Boolean {
        if (leftoverRamMb < model.runtimeRamMb + 200) return false
        return storageAfterBrainMb - (model.fileBytes / (1024 * 1024)) >= storageCushionMb
    }

    private fun fileFits(fileBytes: Long, freeStorageMb: Long): Boolean {
        return freeStorageMb - (fileBytes / (1024 * 1024)) >= storageCushionMb
    }

    private fun none(profile: DeviceProfile, reason: String): Selection {
        return Selection(Tier.NONE, null, null, null, describeHeader(profile) + "\n" + reason)
    }

    private fun describe(
        profile: DeviceProfile,
        tier: Tier,
        llm: ModelSpec,
        kokoro: ModelSpec?,
        sherpa: ModelSpec?,
    ): String {
        val speech = buildString {
            append("Recognizer: ")
            append(if (sherpa != null) "local streaming model is optional" else "Android")
            append("\nVoice: ")
            append(if (kokoro != null) "Kokoro is optional" else "Android")
        }
        val tierName = if (tier == Tier.COMFORTABLE) "comfortable" else "tight"
        return describeHeader(profile) +
            "\nTier: $tierName" +
            "\nBrain: ${llm.displayName}" +
            "\nThinking: ${if (llm.supportsThinking) "yes, short cap on the tool turn" else "this model calls tools without a thinking pass"}" +
            "\n$speech" +
            "\nRuntime: CPU. Vulkan on the device: ${if (profile.vulkan) "yes" else "no"}."
    }

    private fun describeHeader(profile: DeviceProfile): String {
        return "RAM ${profile.availRamMb} MB free of ${profile.totalRamMb} MB" +
            "\nStorage ${profile.freeStorageMb} MB free" +
            "\nCPU ${profile.abi}" +
            "\nAndroid recognizer: ${if (profile.onDeviceStt) "yes" else "no"}" +
            "\nAndroid voice: ${if (profile.androidTts) "yes" else "no"}"
    }
}
