package com.emc.emc_shippingscanner

data class MaterialItem(
    val materialCode: String,
    val boxes: Int,           // всего коробок
    var scannedBoxes: Int,    // отсканировано
    val scannedLabels: MutableList<String> = mutableListOf()
)