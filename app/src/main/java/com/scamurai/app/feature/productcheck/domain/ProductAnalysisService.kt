package com.scamurai.app.feature.productcheck.domain

import com.scamurai.app.feature.productcheck.domain.model.*

/**
 * Domain boundary for product authenticity analysis.
 */
interface ProductAnalysisService {
    fun analyze(
        request: ProductAnalysisRequest,
        callback: (Result<ProductAssessment>) -> Unit
    )

    fun startChat(
        productImageBase64: String?,
        productImageMime: String?,
        productName: String,
        sellerClaims: String,
        callback: (Result<ChatResponseData>) -> Unit
    )

    fun sendChatMessage(
        sessionId: String,
        message: String,
        evidenceImageBase64: String?,
        evidenceImageMime: String?,
        callback: (Result<ChatResponseData>) -> Unit
    )
}
