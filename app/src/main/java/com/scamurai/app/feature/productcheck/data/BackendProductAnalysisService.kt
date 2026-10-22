package com.scamurai.app.feature.productcheck.data

import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.scamurai.app.BuildConfig
import com.scamurai.app.feature.productcheck.domain.ProductAnalysisService
import com.scamurai.app.feature.productcheck.domain.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.URL
import java.net.UnknownHostException

/**
 * Calls only a configured secure backend. The backend, not this Android app, owns the Gemini key
 * and any trusted verification credentials. The expected response schema is documented by the
 * fields parsed below and intentionally rejects unsupported VERIFIED results.
 */
class BackendProductAnalysisService : ProductAnalysisService {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun analyze(
        request: ProductAnalysisRequest,
        callback: (Result<ProductAssessment>) -> Unit
    ) {
        Thread {
            val result = runCatching { performRequest(request) }
                .recoverCatching { error ->
                    if (error is AnalysisException) throw error
                    throw AnalysisException(
                        "The analysis service could not be reached. Check your connection and try again.",
                        error
                    )
                }
            mainHandler.post { callback(result) }
        }.apply {
            setName("scamurai-product-analysis")
            start()
        }
    }

    override fun startChat(
        productImageBase64: String?,
        productImageMime: String?,
        productName: String,
        sellerClaims: String,
        callback: (Result<ChatResponseData>) -> Unit
    ) {
        Thread {
            val result = runCatching {
                val body = JSONObject().apply {
                    put("product_name", productName)
                    put("seller_claims", sellerClaims)
                    if (productImageBase64 != null) {
                        put("product_image_base64", productImageBase64)
                        put("product_image_mime", productImageMime ?: "image/jpeg")
                    }
                }
                val rawResponse = postJsonWithFallback("/authenticity/chat/start", body.toString())
                parseChatResponse(rawResponse)
            }.recoverCatching { error ->
                if (error is AnalysisException) throw error
                throw AnalysisException(
                    "Service error: ${error.message ?: error.javaClass.simpleName}",
                    error
                )
            }
            mainHandler.post { callback(result) }
        }.apply {
            setName("scamurai-chat-start")
            start()
        }
    }

    override fun sendChatMessage(
        sessionId: String,
        message: String,
        evidenceImageBase64: String?,
        evidenceImageMime: String?,
        callback: (Result<ChatResponseData>) -> Unit
    ) {
        Thread {
            val result = runCatching {
                val body = JSONObject().apply {
                    put("message", message)
                    if (evidenceImageBase64 != null) {
                        put("evidence_image_base64", evidenceImageBase64)
                        put("evidence_image_mime", evidenceImageMime ?: "image/jpeg")
                    }
                }
                val rawResponse = postJsonWithFallback("/authenticity/chat/$sessionId/message", body.toString())
                parseChatResponse(rawResponse)
            }.recoverCatching { error ->
                if (error is AnalysisException) throw error
                throw AnalysisException(
                    "Message error: ${error.message ?: error.javaClass.simpleName}",
                    error
                )
            }
            mainHandler.post { callback(result) }
        }.apply {
            setName("scamurai-chat-message")
            start()
        }
    }

    private fun getChatBaseUrls(): List<String> {
        val configured = BuildConfig.AI_BACKEND_URL.trim()
        if (configured.isNotBlank()) {
            return listOf(configured.removeSuffix("/analyze").removeSuffix("/"))
        }
        return listOf(
            "http://127.0.0.1:8000/api/v1",
            "http://localhost:8000/api/v1",
            "http://10.0.2.2:8000/api/v1"
        )
    }

    private fun postJsonWithFallback(path: String, jsonBody: String): String {
        var lastException: Exception? = null
        for (baseUrl in getChatBaseUrls()) {
            try {
                return postJson("$baseUrl$path", jsonBody)
            } catch (e: AnalysisException) {
                // A valid HTTP response (including a server error) must not be replayed
                // against another host. Replaying a POST can duplicate a chat message.
                throw e
            } catch (e: Exception) {
                lastException = e
                // Only try the next development address when this endpoint was not
                // reachable. A read timeout means the server is processing the request;
                // retrying it would make the user wait for multiple full timeouts.
                if (!isEndpointUnavailable(e)) break
            }
        }

        if (lastException != null && !isEndpointUnavailable(lastException!!)) {
            throw AnalysisException(
                "The backend took too long to respond. Please try again in a moment.",
                lastException
            )
        }
        throw AnalysisException(
            "Could not connect to the verification backend. Check that it is running and try again.",
            lastException
        )
    }

    private fun isEndpointUnavailable(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is ConnectException || current is NoRouteToHostException || current is UnknownHostException) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun postJson(endpoint: String, jsonBody: String): String {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 60_000
            readTimeout = 120_000
            doOutput = true
            doInput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val responseBody = readResponse(connection, code)
            if (code !in 200..299) {
                throw AnalysisException("Verification service returned HTTP $code: $responseBody")
            }
            return responseBody
        } finally {
            connection.disconnect()
        }
    }

    private fun parseChatResponse(responseBody: String): ChatResponseData {
        val json = JSONObject(responseBody)
        val sessionId = json.optString("session_id")
        val replyText = json.optString("reply_text")
        val stageObj = json.optJSONObject("stage") ?: JSONObject()

        val questionsList = mutableListOf<SellerInterrogationQuestion>()
        val questionsArr = stageObj.optJSONArray("suggested_seller_questions")
        if (questionsArr != null) {
            for (i in 0 until questionsArr.length()) {
                val q = questionsArr.optJSONObject(i) ?: continue
                questionsList.add(
                    SellerInterrogationQuestion(
                        question = q.optString("question"),
                        expectedGenuineAnswer = q.optString("expected_genuine_answer"),
                        redFlag = q.optString("red_flag")
                    )
                )
            }
        }

        val redFlagsList = mutableListOf<String>()
        val redFlagsArr = stageObj.optJSONArray("red_flags_detected")
        if (redFlagsArr != null) {
            for (i in 0 until redFlagsArr.length()) {
                redFlagsList.add(redFlagsArr.optString(i))
            }
        }

        val stage = VerificationStageData(
            stageName = stageObj.optString("stage_name", "VENDOR_INTERROGATION"),
            overallStatus = stageObj.optString("overall_status", "INVESTIGATING"),
            governingBody = stageObj.optString("governing_body", "Official Regulatory Authority"),
            requiredCertificateOrMark = stageObj.optString("required_certificate_or_mark", "Standard Verification Mark"),
            isMandatory = stageObj.optBoolean("is_mandatory", false),
            officialVerificationUrl = stageObj.optString("official_verification_url"),
            suggestedSellerQuestions = questionsList,
            requestedEvidencePrompt = stageObj.optString("requested_evidence_prompt").takeIf { it.isNotBlank() },
            redFlagsDetected = redFlagsList
        )

        return ChatResponseData(sessionId, replyText, stage)
    }

    private fun performRequest(request: ProductAnalysisRequest): ProductAssessment {
        val endpoint = BuildConfig.AI_BACKEND_URL.trim()
        if (endpoint.isEmpty()) {
            throw AnalysisException(
                "No secure analysis service is configured. Configure AI_BACKEND_URL with an HTTPS backend; no AI result was created."
            )
        }
        if (!endpoint.startsWith("https://", ignoreCase = true) && !endpoint.startsWith("http://10.0.2.2")) {
            throw AnalysisException("The configured analysis service must use HTTPS.")
        }

            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 60_000
                readTimeout = 120_000
                doOutput = true
                doInput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

        try {
            connection.outputStream.use { output ->
                output.write(buildRequestJson(request).toString().toByteArray(Charsets.UTF_8))
            }

            val code = connection.responseCode
            val responseBody = readResponse(connection, code)
            when {
                code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN ->
                    throw AnalysisException("The analysis service rejected its configuration. Ask the service owner to check authentication.")
                code == 429 ->
                    throw AnalysisException("The analysis service is rate-limited. Wait a moment and try again.")
                code !in 200..299 ->
                    throw AnalysisException("The analysis service is unavailable right now (HTTP $code). Try again later.")
                responseBody.isBlank() ->
                    throw AnalysisException("The analysis service returned an empty response.")
            }

            return parseAssessment(responseBody, request)
        } catch (error: AnalysisException) {
            throw error
        } catch (error: Exception) {
            throw AnalysisException(
                "The analysis service could not be reached. Check your connection and try again.",
                error
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun readResponse(connection: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            ?: return ""
        return stream.use { input ->
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                reader.readText()
            }
        }
    }

    private fun buildRequestJson(request: ProductAnalysisRequest): JSONObject = JSONObject().apply {
        put("schema", "scamurai_product_authenticity_v1")
        put("productName", request.productName)
        put("category", request.category)
        put("sellerClaims", request.sellerClaims)
        put("productImage", request.productImageBase64?.let {
            JSONObject().apply {
                put("mimeType", request.productImageMimeType ?: "image/jpeg")
                put("base64", it)
            }
        } ?: JSONObject.NULL)
        put("evidence", JSONArray().apply {
            request.evidence.forEach { item ->
                put(JSONObject().apply {
                    put("name", item.name)
                    put("mimeType", item.mimeType)
                    if (item.base64 == null) put("base64", JSONObject.NULL) else put("base64", item.base64)
                })
            }
        })
        put("instructions", "Return JSON only. Do not claim a trusted verification unless an appropriate trusted source was actually checked. Distinguish observations, suggestions, and independently verified facts.")
    }

    private fun parseAssessment(body: String, request: ProductAnalysisRequest): ProductAssessment {
        val root = try {
            JSONObject(body)
        } catch (error: Exception) {
            throw AnalysisException("The analysis service returned invalid data. Try again.", error)
        }
        val node = root.optJSONObject("assessment") ?: root
        val statusText = node.optString("overallAssessment")
            .ifBlank { node.optString("status") }
            .trim()
            .uppercase()
        val status = when (statusText) {
            "VERIFIED" -> AssessmentStatus.VERIFIED
            "SUSPICIOUS" -> AssessmentStatus.SUSPICIOUS
            "UNVERIFIED" -> AssessmentStatus.UNVERIFIED
            "VERIFICATION_UNAVAILABLE", "VERIFICATION UNAVAILABLE" -> AssessmentStatus.VERIFICATION_UNAVAILABLE
            else -> throw AnalysisException("The analysis service returned an unsupported assessment.")
        }

        val explanation = node.optString("explanation").trim()
        if (explanation.isBlank()) throw AnalysisException("The analysis service returned no assessment explanation.")

        val claims = parseClaims(node.optJSONArray("claimsExamined") ?: JSONArray())
        val evidence = parseEvidence(node.optJSONArray("evidenceReview") ?: JSONArray())
        val incomplete = parseStrings(node.optJSONArray("incompleteChecks"))
        val recommendations = parseStrings(node.optJSONArray("recommendations"))
        val questions = parseQuestions(node.optJSONArray("questionsToAsk") ?: node.optJSONArray("questions"))
        val warningSigns = parseStrings(node.optJSONArray("warningSigns"))
        val independentlyVerified = node.optBoolean("independentlyVerified", false)
        val trustedSource = node.optString("trustedVerificationSource").trim()

        if (status == AssessmentStatus.VERIFIED) {
            val hasClaimSource = claims.any {
                it.status.uppercase() == "VERIFIED" && it.trustedSource.isNotBlank()
            }
            if (!independentlyVerified || trustedSource.isBlank() || !hasClaimSource) {
                throw AnalysisException(
                    "The analysis response could not support a VERIFIED result with a trusted source. Try again or use UNVERIFIED guidance."
                )
            }
        }
        if (status == AssessmentStatus.SUSPICIOUS && warningSigns.isEmpty() && claims.none {
                it.status.uppercase() == "SUSPICIOUS" || it.status.uppercase() == "CONTRADICTED"
            }) {
            throw AnalysisException("The analysis response did not provide specific warning signs for a SUSPICIOUS result.")
        }

        return ProductAssessment(
            productName = node.optString("productName").trim().ifBlank { request.productName.ifBlank { "Unidentified product" } },
            sellerClaims = node.optString("sellerClaims").trim().ifBlank { request.sellerClaims },
            overallStatus = status,
            explanation = explanation,
            claimsExamined = claims,
            evidenceReview = evidence,
            incompleteChecks = incomplete,
            recommendations = recommendations,
            questions = questions,
            warningSigns = warningSigns,
            independentlyVerified = independentlyVerified,
            trustedVerificationSource = trustedSource
        )
    }

    private fun parseClaims(array: JSONArray): List<ClaimAssessment> = buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            add(
                ClaimAssessment(
                    claim = item.optString("claim").trim().ifBlank { "Claim not specified" },
                    status = item.optString("status").trim().ifBlank { "UNVERIFIED" },
                    explanation = item.optString("explanation").trim().ifBlank { "No explanation supplied." },
                    evidence = item.optString("evidence").trim().ifBlank { "No supporting evidence identified." },
                    trustedSource = item.optString("trustedSource").trim()
                )
            )
        }
    }

    private fun parseEvidence(array: JSONArray): List<EvidenceAssessment> = buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            add(
                EvidenceAssessment(
                    item = item.optString("item").trim().ifBlank { "Evidence item" },
                    relation = item.optString("relation").trim().ifBlank { "RELEVANCE UNCLEAR" },
                    details = item.optString("details").trim().ifBlank { "No details supplied." },
                    verificationState = item.optString("verificationState").trim().ifBlank { "NOT VERIFIED" },
                    trustedSource = item.optString("trustedSource").trim()
                )
            )
        }
    }

    private fun parseQuestions(array: JSONArray?): List<SellerQuestion> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val question = item.optString("question").trim()
                if (question.isBlank()) continue
                add(
                    SellerQuestion(
                        question = question,
                        whyItMatters = item.optString("whyItMatters").trim().ifBlank { "This helps clarify the seller's claim." },
                        usefulEvidence = item.optString("usefulEvidence").trim().ifBlank { "A specific document or official reference would be useful." },
                        warningSigns = item.optString("warningSigns").trim().ifBlank { "Avoid treating a missing answer alone as proof of a counterfeit." }
                    )
                )
            }
        }
    }

    private fun parseStrings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index).trim()
                if (value.isNotBlank()) add(value)
            }
        }
    }
}
