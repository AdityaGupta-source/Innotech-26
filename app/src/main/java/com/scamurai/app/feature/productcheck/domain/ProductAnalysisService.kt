package com.scamurai.app.feature.productcheck.domain

import com.scamurai.app.feature.productcheck.domain.model.ProductAnalysisRequest
import com.scamurai.app.feature.productcheck.domain.model.ProductAssessment

/**
 * Domain boundary for product authenticity analysis.
 *
 * Keeping the UI dependent on this contract makes the backend client replaceable in tests and
 * leaves room for offline or local analysis implementations later.
 */
interface ProductAnalysisService {
    fun analyze(
        request: ProductAnalysisRequest,
        callback: (Result<ProductAssessment>) -> Unit
    )
}
