package com.emc.emc_shippingscanner

data class ShipmentDetail(
    val materialId: Int,
    val materialCode: String,
    val boxes: Int,           // сколько коробок всего
    val amount: Int,          // количество в штуках
    val scannedBoxes: Int,    // сколько коробок отсканировано
    val scannedPercent: Int   // процент
)