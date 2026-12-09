package com.krishna.piko.profile

data class DeviceProfile(
    val totalRamMb: Int,
    val availRamMb: Int,
    val freeStorageMb: Long,
    val abi: String,
    val lowRamDevice: Boolean,
    val vulkan: Boolean,
    val onDeviceStt: Boolean,
    val androidTts: Boolean,
)
