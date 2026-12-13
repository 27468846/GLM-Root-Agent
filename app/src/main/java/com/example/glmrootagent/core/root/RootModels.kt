package com.example.glmrootagent.core.root

data class RootStatus(
    val available: Boolean,
    val authorized: Boolean,
    val uidZero: Boolean,
    val detail: String
)

data class RootRequest(
    val action: String,
    val arguments: Map<String, String>,
    val requestId: String
)

data class RootResponse(
    val success: Boolean,
    val code: String,
    val message: String,
    val payload: Map<String, String>
)
