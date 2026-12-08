package com.example.data.abacatepay

data class AbacateBillingData(
    val id: String,
    val brCode: String,
    val brCodeBase64: String? = null,
    val amount: Long? = null,
    val status: String? = null,
    val expiresAt: String? = null,
    val devMode: Boolean? = null,
    val externalId: String? = null
)
