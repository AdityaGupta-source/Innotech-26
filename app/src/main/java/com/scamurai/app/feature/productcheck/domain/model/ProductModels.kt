package com.scamurai.app.feature.productcheck.domain.model

enum class AssessmentStatus(val displayName: String) {
    VERIFIED("VERIFIED"),
    SUSPICIOUS("SUSPICIOUS"),
    UNVERIFIED("UNVERIFIED"),
    VERIFICATION_UNAVAILABLE("VERIFICATION UNAVAILABLE")
}

data class EvidencePayload(
    val name: String,
    val mimeType: String,
    val base64: String?
)

data class ProductAnalysisRequest(
    val productName: String,
    val category: String,
    val sellerClaims: String,
    val productImageMimeType: String?,
    val productImageBase64: String?,
    val evidence: List<EvidencePayload>
)

data class ClaimAssessment(
    val claim: String,
    val status: String,
    val explanation: String,
    val evidence: String,
    val trustedSource: String
)

data class EvidenceAssessment(
    val item: String,
    val relation: String,
    val details: String,
    val verificationState: String,
    val trustedSource: String
)

data class SellerQuestion(
    val question: String,
    val whyItMatters: String,
    val usefulEvidence: String,
    val warningSigns: String
)

data class ProductAssessment(
    val productName: String,
    val sellerClaims: String,
    val overallStatus: AssessmentStatus,
    val explanation: String,
    val claimsExamined: List<ClaimAssessment>,
    val evidenceReview: List<EvidenceAssessment>,
    val incompleteChecks: List<String>,
    val recommendations: List<String>,
    val questions: List<SellerQuestion>,
    val warningSigns: List<String>,
    val independentlyVerified: Boolean,
    val trustedVerificationSource: String
)

class AnalysisException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class SellerInterrogationQuestion(
    val question: String,
    val expectedGenuineAnswer: String,
    val redFlag: String
)

data class VerificationStageData(
    val stageName: String,
    val overallStatus: String,
    val governingBody: String,
    val requiredCertificateOrMark: String,
    val isMandatory: Boolean,
    val officialVerificationUrl: String,
    val suggestedSellerQuestions: List<SellerInterrogationQuestion>,
    val requestedEvidencePrompt: String?,
    val redFlagsDetected: List<String>
)

data class ChatMessageItem(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val imageBitmap: android.graphics.Bitmap? = null,
    val stageData: VerificationStageData? = null
)

data class ChatResponseData(
    val sessionId: String,
    val replyText: String,
    val stage: VerificationStageData
)
