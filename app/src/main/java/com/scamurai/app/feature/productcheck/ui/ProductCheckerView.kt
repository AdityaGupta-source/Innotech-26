package com.scamurai.app.feature.productcheck.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.scamurai.app.R
import com.scamurai.app.feature.productcheck.domain.ProductAnalysisService
import com.scamurai.app.feature.productcheck.domain.model.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

class ProductCheckerView(
    context: Context,
    private val analysisService: ProductAnalysisService
) : ScrollView(context) {
    private val density = resources.displayMetrics.density
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val content = LinearLayout(context)
    private val categories = listOf(
        "Electronics",
        "Clothing",
        "Footwear",
        "Jewellery",
        "Cosmetics",
        "Handicrafts",
        "Branded goods",
        "Other"
    )

    private lateinit var productPreview: ImageView
    private lateinit var imageStatus: TextView
    private lateinit var chooseImageButton: Button
    private lateinit var takePhotoButton: Button
    private lateinit var productNameInput: EditText
    private lateinit var categorySpinner: Spinner
    private lateinit var sellerClaimsInput: EditText
    private lateinit var addEvidenceButton: Button
    private lateinit var evidenceList: LinearLayout
    private lateinit var analyzeButton: Button
    private lateinit var loadingIndicator: ProgressBar
    private lateinit var analysisStatus: TextView
    private lateinit var questionsContainer: LinearLayout
    private lateinit var resultsContainer: LinearLayout

    private var productBitmap: Bitmap? = null
    private var productImageMimeType: String? = null
    private val evidenceEntries = mutableListOf<EvidenceEntry>()
    private var analysisInProgress = false

    init {
        setBackgroundColor(color(R.color.midnight_navy))
        isFillViewport = true
        clipToPadding = false
        setPadding(dp(20), dp(22), dp(20), dp(32))
        content.orientation = LinearLayout.VERTICAL
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        buildScreen()
    }

    private fun buildScreen() {
        content.addView(buildBrandHeader())
        content.addView(space(24))
        content.addView(textView(getString(R.string.product_checker_title), 30f, R.color.text_white, Typeface.BOLD))
        content.addView(textView(getString(R.string.product_checker_description), 15f, R.color.muted_gray).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        })
        content.addView(space(22))
        content.addView(buildImageCard())
        content.addView(space(16))
        content.addView(buildDetailsCard())
        content.addView(space(16))
        content.addView(buildEvidenceCard())
        content.addView(space(18))
        content.addView(buildAnalyzeArea())
        content.addView(space(18))
        content.addView(buildQuestionsCard())
        content.addView(space(16))
        resultsContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(resultsContainer, marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun buildBrandHeader(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = ImageView(context).apply {
            setImageResource(R.drawable.ic_shield)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = getDrawable(R.drawable.bg_shield_badge)
            contentDescription = getString(R.string.app_name)
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(48), dp(48)))
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = marginParams(0, LayoutParams.WRAP_CONTENT, start = 14)
        }
        labels.addView(textView(getString(R.string.app_name), 24f, R.color.text_white, Typeface.BOLD))
        labels.addView(textView(getString(R.string.protection_label), 10f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.12f
            layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, top = 4)
        })
        row.addView(labels)
        return row
    }

    private fun buildImageCard(): View {
        val card = card()
        card.addView(sectionHeading(getString(R.string.product_image_title)))
        card.addView(textView(getString(R.string.product_image_hint), 13f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })
        productPreview = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = getDrawable(R.drawable.bg_image_placeholder)
            contentDescription = getString(R.string.no_image_selected)
            setImageResource(R.drawable.ic_image)
            setColorFilter(color(R.color.muted_gray))
        }
        card.addView(productPreview, marginParams(LayoutParams.MATCH_PARENT, dp(180), top = 16))
        imageStatus = textView(getString(R.string.no_image_selected), 12f, R.color.muted_gray).apply {
            gravity = Gravity.CENTER
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        }
        card.addView(imageStatus)
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 14)
        }
        takePhotoButton = actionButton(getString(R.string.take_photo), R.drawable.ic_camera)
        chooseImageButton = actionButton(getString(R.string.choose_image), R.drawable.ic_image)
        actions.addView(takePhotoButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
        actions.addView(chooseImageButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        card.addView(actions)
        takePhotoButton.setOnClickListener { openCamera() }
        chooseImageButton.setOnClickListener { openImagePicker() }
        return card
    }

    private fun buildDetailsCard(): View {
        val card = card()
        card.addView(sectionHeading(getString(R.string.product_details_title)))
        card.addView(fieldLabel(getString(R.string.product_name_label)))
        productNameInput = editText(getString(R.string.product_name_hint), multiLine = false).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(52), top = 7)
        }
        card.addView(productNameInput)
        card.addView(fieldLabel(getString(R.string.category_label)).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 16)
        })
        categorySpinner = Spinner(context, Spinner.MODE_DROPDOWN).apply {
            adapter = CategoryAdapter(context, categories)
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(12), 0, dp(12), 0)
        }
        card.addView(categorySpinner, marginParams(LayoutParams.MATCH_PARENT, dp(52), top = 7))
        card.addView(fieldLabel(getString(R.string.seller_claims_label)).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 16)
        })
        sellerClaimsInput = editText(getString(R.string.seller_claims_hint), multiLine = true).apply {
            minHeight = dp(112)
            gravity = Gravity.TOP or Gravity.START
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(120), top = 7)
        }
        card.addView(sellerClaimsInput)
        return card
    }

    private fun buildEvidenceCard(): View {
        val card = card()
        card.addView(sectionHeading(getString(R.string.supporting_evidence_title)))
        card.addView(textView(getString(R.string.supporting_evidence_hint), 13f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })
        addEvidenceButton = actionButton(getString(R.string.add_evidence), R.drawable.ic_add).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(48), top = 14)
            setOnClickListener { openEvidencePicker() }
        }
        card.addView(addEvidenceButton)
        evidenceList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        }
        card.addView(evidenceList)
        renderEvidenceList()
        return card
    }

    private fun buildAnalyzeArea(): View {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.bg_checker_card)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        wrapper.addView(textView(getString(R.string.analysis_disclosure), 12f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        analyzeButton = Button(context).apply {
            text = getString(R.string.analyze_product)
            isAllCaps = false
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.dark_icon))
            background = getDrawable(R.drawable.bg_primary_action)
            stateListAnimator = null
            minHeight = dp(54)
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(54), top = 16)
            setOnClickListener { beginAnalysis() }
        }
        wrapper.addView(analyzeButton)
        val statusRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
        }
        loadingIndicator = ProgressBar(context).apply {
            isIndeterminate = true
            visibility = View.GONE
        }
        statusRow.addView(loadingIndicator, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(10) })
        analysisStatus = textView("", 13f, R.color.muted_gray).apply { visibility = View.GONE }
        statusRow.addView(analysisStatus, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        wrapper.addView(statusRow)
        return wrapper
    }

    private fun buildQuestionsCard(): View {
        val card = card()
        card.addView(sectionHeading(getString(R.string.questions_title)))
        questionsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        }
        card.addView(questionsContainer)
        renderQuestions(emptyList())
        return card
    }

    private fun beginAnalysis() {
        if (analysisInProgress) return
        findFocus()?.clearFocus()
        val name = productNameInput.text.toString().trim()
        val claims = sellerClaimsInput.text.toString().trim()
        if (productBitmap == null && name.isBlank() && claims.isBlank()) {
            showError("Add a product photo, product name, or seller claim before analyzing.")
            if (name.isBlank()) productNameInput.requestFocus()
            return
        }

        analysisInProgress = true
        analyzeButton.isEnabled = false
        loadingIndicator.visibility = View.VISIBLE
        analysisStatus.visibility = View.VISIBLE
        analysisStatus.setTextColor(color(R.color.muted_gray))
        analysisStatus.text = getString(R.string.analysis_loading)
        resultsContainer.removeAllViews()

        val category = categories.getOrNull(categorySpinner.selectedItemPosition) ?: categories.last()
        Thread {
            val requestResult = runCatching {
                ProductAnalysisRequest(
                    productName = name,
                    category = category,
                    sellerClaims = claims,
                    productImageMimeType = productImageMimeType,
                    productImageBase64 = productBitmap?.let { encodeBitmap(it) },
                    evidence = evidenceEntries.map { entry ->
                        EvidencePayload(
                            name = if (entry.relation.isBlank()) entry.name else "${entry.name} — relates to: ${entry.relation}",
                            mimeType = entry.mimeType,
                            base64 = readUriAsBase64(entry.uri)
                        )
                    }
                )
            }
            mainHandler.post {
                requestResult.fold(
                    onSuccess = { request ->
                        analysisService.analyze(request) { result ->
                            analysisInProgress = false
                            analyzeButton.isEnabled = true
                            loadingIndicator.visibility = View.GONE
                            result.fold(
                                onSuccess = { assessment -> showAssessment(assessment) },
                                onFailure = { error -> showError(error.message ?: getString(R.string.assessment_not_available)) }
                            )
                        }
                    },
                    onFailure = { error ->
                        analysisInProgress = false
                        analyzeButton.isEnabled = true
                        loadingIndicator.visibility = View.GONE
                        showError("The selected product information could not be prepared: ${error.message ?: "unsupported file"}")
                    }
                )
            }
        }.apply {
            setName("scamurai-product-request-preparation")
            start()
        }
    }

    private fun showAssessment(assessment: ProductAssessment) {
        analysisStatus.visibility = View.VISIBLE
        analysisStatus.setTextColor(color(R.color.electric_green))
        analysisStatus.text = "Analysis complete. Review the evidence limits before deciding."
        resultsContainer.removeAllViews()

        val card = card()
        card.addView(sectionHeading(getString(R.string.results_title)))
        val status = TextView(context).apply {
            text = statusText(assessment.overallStatus)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(statusTextColor(assessment.overallStatus))
            background = statusBackground(assessment.overallStatus)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, top = 12)
        }
        card.addView(status)
        if (productBitmap != null) {
            val image = ImageView(context).apply {
                setImageBitmap(productBitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Product image in assessment"
            }
            card.addView(image, marginParams(LayoutParams.MATCH_PARENT, dp(150), top = 14))
        }
        card.addView(resultLabel("Product name"))
        card.addView(resultText(assessment.productName))
        card.addView(resultLabel("Seller's claims", top = 12))
        card.addView(resultText(assessment.sellerClaims.ifBlank { "No seller claims were provided." }))
        card.addView(resultLabel("Assessment explanation", top = 12))
        card.addView(resultText(assessment.explanation))
        card.addView(textView("AI observations and suggestions are not independent proof. A VERIFIED status is shown only when the response identifies a trusted source for a specific claim.", 12f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        })
        if (assessment.warningSigns.isNotEmpty()) {
            card.addView(resultLabel("Specific warning signs", top = 16))
            addBulletList(card, assessment.warningSigns, "No specific warning signs were returned.")
        }
        if (assessment.trustedVerificationSource.isNotBlank()) {
            card.addView(resultLabel("Trusted source", top = 12))
            card.addView(resultText(assessment.trustedVerificationSource))
        }
        card.addView(resultLabel(getString(R.string.claims_examined_title), top = 18))
        addClaims(card, assessment.claimsExamined)
        card.addView(resultLabel(getString(R.string.evidence_review_title), top = 18))
        addEvidenceReviews(card, assessment.evidenceReview)
        card.addView(resultLabel(getString(R.string.checks_incomplete_title), top = 18))
        addBulletList(card, assessment.incompleteChecks, "No incomplete checks were returned; confirm the source limitations above before relying on the result.")
        card.addView(resultLabel(getString(R.string.next_steps_title), top = 18))
        addBulletList(card, assessment.recommendations, "No specific next step was returned. Consider asking for claim-specific documentation before buying.")
        resultsContainer.addView(card)
        renderQuestions(assessment.questions)
    }

    private fun showError(message: String) {
        analysisStatus.visibility = View.VISIBLE
        analysisStatus.setTextColor(color(R.color.warning_amber))
        analysisStatus.text = message
        loadingIndicator.visibility = View.GONE
        resultsContainer.removeAllViews()
        val card = card()
        card.addView(sectionHeading(getString(R.string.analysis_error_title)))
        card.addView(textView(message, 14f, R.color.warning_amber).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        })
        card.addView(actionButton(getString(R.string.retry_analysis), R.drawable.ic_product_check).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(48), top = 14)
            setOnClickListener { beginAnalysis() }
        })
        resultsContainer.addView(card)
    }

    private fun renderQuestions(questions: List<SellerQuestion>) {
        questionsContainer.removeAllViews()
        if (questions.isEmpty()) {
            questionsContainer.addView(textView(getString(R.string.questions_empty), 13f, R.color.muted_gray).apply {
                setLineSpacing(dp(2).toFloat(), 1f)
            })
            return
        }
        questions.forEachIndexed { index, question ->
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = getDrawable(R.drawable.bg_secondary_action)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, bottom = if (index == questions.lastIndex) 0 else 10)
            }
            item.addView(textView("${index + 1}. ${question.question}", 15f, R.color.text_white, Typeface.BOLD))
            item.addView(detailLine("Why it matters", question.whyItMatters))
            item.addView(detailLine("Useful answer or evidence", question.usefulEvidence))
            item.addView(detailLine("Warning signs", question.warningSigns))
            questionsContainer.addView(item)
        }
    }

    private fun addClaims(parent: LinearLayout, claims: List<ClaimAssessment>) {
        if (claims.isEmpty()) {
            parent.addView(resultText("No claim-level review was returned."))
            return
        }
        claims.forEach { claim ->
            val item = resultItem()
            item.addView(textView("${claim.status.uppercase()}: ${claim.claim}", 14f, R.color.text_white, Typeface.BOLD))
            item.addView(detailLine("Finding", claim.explanation))
            item.addView(detailLine("Related evidence", claim.evidence))
            if (claim.trustedSource.isNotBlank()) item.addView(detailLine("Source", claim.trustedSource))
            parent.addView(item)
        }
    }

    private fun addEvidenceReviews(parent: LinearLayout, evidence: List<EvidenceAssessment>) {
        if (evidence.isEmpty()) {
            parent.addView(resultText("No evidence review was returned. Added files are not independently verified by this app."))
            return
        }
        evidence.forEach { review ->
            val item = resultItem()
            item.addView(textView("${review.verificationState}: ${review.item}", 14f, R.color.text_white, Typeface.BOLD))
            item.addView(detailLine("Relation to claim", review.relation))
            item.addView(detailLine("Review", review.details))
            if (review.trustedSource.isNotBlank()) item.addView(detailLine("Source", review.trustedSource))
            parent.addView(item)
        }
    }

    private fun addBulletList(parent: LinearLayout, values: List<String>, emptyText: String) {
        val rows = if (values.isEmpty()) listOf(emptyText) else values
        rows.forEach { value ->
            parent.addView(textView("•  $value", 13f, R.color.muted_gray).apply {
                setLineSpacing(dp(2).toFloat(), 1f)
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 5)
            })
        }
    }

    private fun renderEvidenceList() {
        evidenceList.removeAllViews()
        if (evidenceEntries.isEmpty()) {
            evidenceList.addView(textView("No supporting evidence added yet.", 12f, R.color.muted_gray))
            return
        }
        evidenceEntries.forEachIndexed { index, entry ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = getDrawable(R.drawable.bg_secondary_action)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, bottom = 8)
            }
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val fileText = textView(entry.name, 13f, R.color.text_white, Typeface.BOLD).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            header.addView(fileText, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            val remove = ImageButton(context).apply {
                setImageResource(R.drawable.ic_add)
                rotation = 45f
                setColorFilter(color(R.color.danger_coral))
                background = null
                contentDescription = "Remove ${entry.name}"
                setOnClickListener {
                    evidenceEntries.removeAt(index)
                    renderEvidenceList()
                }
            }
            header.addView(remove, LinearLayout.LayoutParams(dp(36), dp(36)))
            row.addView(header)
            row.addView(textView(entry.mimeType, 11f, R.color.muted_gray))
            val relation = editText("How does this relate to a seller claim?", multiLine = false).apply {
                setText(entry.relation)
                setTextSize(12f)
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(44), top = 8)
                setOnFocusChangeListener { _, hasFocus ->
                    if (!hasFocus) entry.relation = text.toString().trim()
                }
            }
            row.addView(relation)
            evidenceList.addView(row)
        }
    }

    private fun openCamera() {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        try {
            (context as Activity).startActivityForResult(intent, REQUEST_CAMERA)
        } catch (_: ActivityNotFoundException) {
            showError("No camera application is available. You can choose an existing image instead.")
        } catch (_: SecurityException) {
            showError("Camera access was denied by the device. You can choose an existing image instead.")
        }
    }

    private fun openImagePicker() {
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
        }
        try {
            (context as Activity).startActivityForResult(intent, REQUEST_PRODUCT_IMAGE)
        } catch (_: Exception) {
            showError("The device image picker is unavailable. Try taking a photo instead.")
        }
    }

    private fun openEvidencePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf", "text/plain"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            (context as Activity).startActivityForResult(intent, REQUEST_EVIDENCE)
        } catch (_: Exception) {
            showError("The document picker is unavailable on this device.")
        }
    }

    fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_CAMERA -> {
                val bitmap = data.extras?.get("data") as? Bitmap
                if (bitmap == null) {
                    showError("The camera did not return a readable image. Try again or choose an existing image.")
                } else {
                    setProductBitmap(bitmap, "image/jpeg")
                }
            }
            REQUEST_PRODUCT_IMAGE -> {
                val uri = data.data ?: return
                try {
                    val bitmap = decodeBitmap(uri)
                    if (bitmap == null) throw IOException("unsupported image")
                    setProductBitmap(bitmap, context.contentResolver.getType(uri) ?: "image/jpeg")
                } catch (_: OutOfMemoryError) {
                    showError("This image is too large to process. Choose a smaller image.")
                } catch (_: Exception) {
                    showError("This image could not be read. Choose another image format.")
                }
            }
            REQUEST_EVIDENCE -> addEvidenceFromResult(data)
        }
    }

    @SuppressLint("WrongConstant")
    private fun addEvidenceFromResult(data: Intent) {
        val uris = mutableListOf<Uri>()
        data.data?.let { uris += it }
        val clipData: ClipData? = data.clipData
        if (clipData != null) {
            for (index in 0 until clipData.itemCount) uris += clipData.getItemAt(index).uri
        }
        uris.distinct().forEach { uri ->
            if (evidenceEntries.any { it.uri == uri }) return@forEach
            try {
                val persistableFlags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                if (persistableFlags != 0) context.contentResolver.takePersistableUriPermission(uri, persistableFlags)
            } catch (_: Exception) {
                // Some providers do not offer persistable permissions; the current grant is enough.
            }
            evidenceEntries += EvidenceEntry(
                uri = uri,
                name = displayName(uri),
                mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream",
                relation = ""
            )
        }
        renderEvidenceList()
    }

    private fun setProductBitmap(bitmap: Bitmap, mimeType: String) {
        productBitmap = bitmap
        productImageMimeType = mimeType
        productPreview.clearColorFilter()
        productPreview.setImageBitmap(bitmap)
        productPreview.contentDescription = "Selected product image"
        imageStatus.text = "Image selected. Replace it any time before analysis."
        imageStatus.setTextColor(color(R.color.electric_green))
        takePhotoButton.text = "Retake photo"
        chooseImageButton.text = getString(R.string.replace_image)
    }

    private fun decodeBitmap(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { input -> BitmapFactory.decodeStream(input, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        return context.contentResolver.openInputStream(uri).use { input -> BitmapFactory.decodeStream(input, null, options) }
    }

    private fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (max(width / sample, height / sample) > MAX_IMAGE_DIMENSION) sample *= 2
        return sample
    }

    private fun encodeBitmap(bitmap: Bitmap): String {
        val scale = min(1f, MAX_IMAGE_DIMENSION.toFloat() / max(bitmap.width, bitmap.height).toFloat())
        val uploadBitmap = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        val output = ByteArrayOutputStream()
        uploadBitmap.compress(Bitmap.CompressFormat.JPEG, 84, output)
        if (uploadBitmap !== bitmap) uploadBitmap.recycle()
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }

    private fun readUriAsBase64(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    total += count
                    if (total > MAX_EVIDENCE_BYTES) return null
                    output.write(buffer, 0, count)
                }
                Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index)
            }
        }
        return uri.lastPathSegment ?: "Selected evidence"
    }

    private fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = getDrawable(R.drawable.bg_checker_card)
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    private fun resultItem(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = getDrawable(R.drawable.bg_secondary_action)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
    }

    private fun sectionHeading(value: String): TextView = textView(value, 18f, R.color.text_white, Typeface.BOLD)

    private fun fieldLabel(value: String): TextView = textView(value, 12f, R.color.accent_blue, Typeface.BOLD).apply {
        letterSpacing = 0.04f
    }

    private fun resultLabel(value: String, top: Int = 8): TextView = textView(value, 11f, R.color.accent_blue, Typeface.BOLD).apply {
        letterSpacing = 0.04f
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = top)
    }

    private fun resultText(value: String): TextView = textView(value, 14f, R.color.text_white).apply {
        setLineSpacing(dp(2).toFloat(), 1f)
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 5)
    }

    private fun detailLine(label: String, value: String): TextView = textView("$label: $value", 12f, R.color.muted_gray).apply {
        setLineSpacing(dp(2).toFloat(), 1f)
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
    }

    private fun editText(hint: String, multiLine: Boolean): EditText = EditText(context).apply {
        this.hint = hint
        setHintTextColor(color(R.color.muted_gray))
        setTextColor(color(R.color.text_white))
        textSize = 14f
        background = getDrawable(R.drawable.bg_input)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        inputType = if (multiLine) {
            android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        } else {
            android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
    }

    private fun actionButton(label: String, iconRes: Int): Button = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color(R.color.text_white))
        background = getDrawable(R.drawable.bg_secondary_action)
        stateListAnimator = null
        minHeight = dp(48)
        setPadding(dp(8), 0, dp(8), 0)
        val icon = getDrawable(iconRes)
        icon?.setTint(color(R.color.accent_blue))
        setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
        compoundDrawablePadding = dp(7)
    }

    private fun textView(value: String, size: Float, colorRes: Int, style: Int = Typeface.NORMAL): TextView = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color(colorRes))
        typeface = Typeface.create(Typeface.DEFAULT, style)
        includeFontPadding = false
    }

    private fun statusText(status: AssessmentStatus): String = when (status) {
        AssessmentStatus.VERIFIED -> "✓  VERIFIED"
        AssessmentStatus.SUSPICIOUS -> "!  SUSPICIOUS"
        AssessmentStatus.UNVERIFIED -> "?  UNVERIFIED"
        AssessmentStatus.VERIFICATION_UNAVAILABLE -> "—  VERIFICATION UNAVAILABLE"
    }

    private fun statusTextColor(status: AssessmentStatus): Int = when (status) {
        AssessmentStatus.VERIFIED -> color(R.color.dark_icon)
        AssessmentStatus.SUSPICIOUS -> color(R.color.dark_icon)
        AssessmentStatus.UNVERIFIED -> color(R.color.text_white)
        AssessmentStatus.VERIFICATION_UNAVAILABLE -> color(R.color.text_white)
    }

    private fun statusBackground(status: AssessmentStatus): GradientDrawable {
        val backgroundColor = when (status) {
            AssessmentStatus.VERIFIED -> color(R.color.electric_green)
            AssessmentStatus.SUSPICIOUS -> color(R.color.warning_amber)
            AssessmentStatus.UNVERIFIED -> color(R.color.info_lavender)
            AssessmentStatus.VERIFICATION_UNAVAILABLE -> color(R.color.border_gray)
        }
        return GradientDrawable().apply {
            setColor(backgroundColor)
            cornerRadius = dp(12).toFloat()
        }
    }

    private fun space(height: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun marginParams(width: Int, height: Int, top: Int = 0, bottom: Int = 0, start: Int = 0, end: Int = 0): ViewGroup.MarginLayoutParams =
        ViewGroup.MarginLayoutParams(width, height).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
            marginStart = dp(start)
            marginEnd = dp(end)
        }

    private fun dp(value: Int): Int = (value * density).toInt()
    private fun color(resource: Int): Int = resources.getColor(resource)
    private fun getString(resource: Int): String = resources.getString(resource)
    private fun getDrawable(resource: Int) = resources.getDrawable(resource, context.theme)

    private data class EvidenceEntry(
        val uri: Uri,
        val name: String,
        val mimeType: String,
        var relation: String
    )

    private class CategoryAdapter(context: Context, private val values: List<String>) : ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, values) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = spinnerText(values[position], parent, false)
        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View = spinnerText(values[position], parent, true)

        private fun spinnerText(value: String, parent: ViewGroup, dropdown: Boolean): TextView = TextView(context).apply {
            text = value
            textSize = 14f
            setTextColor(resources.getColor(R.color.text_white))
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * resources.displayMetrics.density).toInt(), 0, (14 * resources.displayMetrics.density).toInt(), 0)
            if (dropdown) {
                setBackgroundColor(resources.getColor(R.color.card_navy))
                minHeight = (48 * resources.displayMetrics.density).toInt()
            }
        }
    }

    companion object {
        private const val REQUEST_CAMERA = 2101
        private const val REQUEST_PRODUCT_IMAGE = 2102
        private const val REQUEST_EVIDENCE = 2103
        private const val MAX_IMAGE_DIMENSION = 1600
        private const val MAX_EVIDENCE_BYTES = 4 * 1024 * 1024
    }
}
