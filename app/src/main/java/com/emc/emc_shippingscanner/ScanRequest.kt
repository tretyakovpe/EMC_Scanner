package com.emc.emc_shippingscanner

data class ScanRequest(
    val shipmentId: Int,
    val materialCode: String,
    val labelNumber: String
)