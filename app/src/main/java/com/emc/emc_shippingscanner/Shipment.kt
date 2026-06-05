package com.emc.emc_shippingscanner

data class Shipment(
    val id: Int,
    val number: String,
    val date: String,
    val completed: Boolean,
    val done: Boolean,
    val progress: Int
)