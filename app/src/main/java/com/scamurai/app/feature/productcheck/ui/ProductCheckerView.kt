package com.scamurai.app.feature.productcheck.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.scamurai.app.R
import com.scamurai.app.feature.productcheck.domain.ProductAnalysisService
import com.scamurai.app.feature.productcheck.domain.model.*
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * RAG-powered Conversational Product Authenticity Guard.
 * Provides multi-turn, interactive verification grounded in official Indian regulatory standards
 * (GI Registry, BIS Hallmark, Silk Mark, IICT, FSSAI).
 */
class ProductCheckerView(
    context: Context,
    private val analysisService: ProductAnalysisService
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentSessionId: String? = null
    private val messages = mutableListOf<ChatMessageItem>()

    private var pendingBitmap: Bitmap? = null
    private var pendingImageBase64: String? = null

    // UI elements
    private lateinit var chatScrollView: ScrollView
    private lateinit var chatMessagesContainer: LinearLayout
    private lateinit var previewBar: LinearLayout
    private lateinit var previewImage: ImageView
    private lateinit var messageInput: EditText
    private lateinit var sendButton: FrameLayout
    private lateinit var loadingBar: ProgressBar

    init {
        setBackgroundColor(color(R.color.midnight_navy))
        buildView()
        showWelcomeMessage()
    }

    private fun buildView() {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        // 1. Top Navigation & Status Header
        root.addView(buildHeader())

        // 2. Chat messages scroll area
        chatScrollView = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, 0, 1f
            )
            isFillViewport = true
            clipToPadding = false
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }
        chatMessagesContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        chatScrollView.addView(chatMessagesContainer)
        root.addView(chatScrollView)

        // 3. Pending image attachment preview bar
        previewBar = buildPendingAttachmentBar()
        root.addView(previewBar)

        // 4. Loading indicator bar
        loadingBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(4))
        }
        root.addView(loadingBar)

        // 5. Bottom message input row
        root.addView(buildInputRow())

        addView(root)
    }

    private fun buildHeader(): View {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(12))
            setBackgroundColor(color(R.color.navy_navigation))
        }

        val badge = ImageView(context).apply {
            setImageResource(R.drawable.ic_shield)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = getDrawable(R.drawable.bg_shield_badge)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }
        header.addView(badge)

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        }
        titleCol.addView(TextView(context).apply {
            text = "AI Authenticity Guard"
            textSize = 17f
            setTextColor(color(R.color.text_white))
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(context).apply {
            text = "Official Govt Standards • RAG Grounded"
            textSize = 11f
            setTextColor(color(R.color.electric_green))
        })
        header.addView(titleCol)

        // Reset / New Chat Button
        val newChatBtn = TextView(context).apply {
            text = "New Chat"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.accent_blue))
            background = getDrawable(R.drawable.bg_secondary_action)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { resetChat() }
        }
        header.addView(newChatBtn)

        return header
    }

    private fun buildPendingAttachmentBar(): LinearLayout {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(6), dp(16), dp(6))
            setBackgroundColor(color(R.color.card_navy))
        }

        previewImage = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = getDrawable(R.drawable.bg_image_placeholder)
        }
        bar.addView(previewImage)

        val label = TextView(context).apply {
            text = "Photo attached (ready to send)"
            textSize = 12f
            setTextColor(color(R.color.electric_green))
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
        }
        bar.addView(label)

        val removeBtn = TextView(context).apply {
            text = "✕"
            textSize = 16f
            setTextColor(color(R.color.muted_gray))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            isClickable = true
            setOnClickListener { clearPendingImage() }
        }
        bar.addView(removeBtn)

        return bar
    }

    private fun buildInputRow(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            setBackgroundColor(color(R.color.card_navy))
        }

        // Camera trigger button
        val cameraBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_camera)
            setColorFilter(color(R.color.electric_green), PorterDuff.Mode.SRC_IN)
            background = getDrawable(R.drawable.bg_nav_item)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setOnClickListener { launchCamera() }
        }
        row.addView(cameraBtn)

        // Gallery picker button
        val galleryBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_image)
            setColorFilter(color(R.color.accent_blue), PorterDuff.Mode.SRC_IN)
            background = getDrawable(R.drawable.bg_nav_item)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                marginStart = dp(6)
            }
            setOnClickListener { launchGalleryPicker() }
        }
        row.addView(galleryBtn)

        // Text input field
        messageInput = EditText(context).apply {
            hint = "Ask or describe product/claims..."
            setHintTextColor(color(R.color.muted_gray))
            setTextColor(color(R.color.text_white))
            textSize = 14f
            background = getDrawable(R.drawable.bg_input)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            maxLines = 4
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
        }
        row.addView(messageInput)

        // Send Button
        sendButton = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            background = getDrawable(R.drawable.bg_primary_action)
            isClickable = true
            isFocusable = true
            val icon = ImageView(context).apply {
                setImageResource(R.drawable.ic_product_check)
                setColorFilter(color(R.color.dark_icon), PorterDuff.Mode.SRC_IN)
                setPadding(dp(10), dp(10), dp(10), dp(10))
            }
            addView(icon)
            setOnClickListener { handleSend() }
        }
        row.addView(sendButton)

        return row
    }

    private fun showWelcomeMessage() {
        val welcomeText = (
            "👋 **Welcome to Scamurai Authenticity Guard!**\n\n" +
            "I verify products against **official Indian regulatory standards** (GI Registry, BIS Hallmark, Silk Mark, IICT Srinagar, FSSAI) to protect you from fake goods and inflated tourist prices.\n\n" +
            "📸 **To get started:** Take or upload a photo of the product you are looking to buy and tell me what the seller is claiming (e.g. *100% Pashmina, 22K Gold, Pure Kashmiri Kesar*).\n\n" +
            "I'll tell you if official certification is required by law and give you questions to interrogate the seller!"
        )
        val initialItem = ChatMessageItem(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = welcomeText
        )
        messages.add(initialItem)
        renderMessage(initialItem)

        // Render suggested quick tags
        renderQuickSuggestions()
    }

    private fun renderQuickSuggestions() {
        val suggestions = listOf(
            "Kashmiri Pashmina Shawl",
            "Kashmir Saffron (Kesar)",
            "Gold Jewellery / Hallmark",
            "Pure Silk Saree",
            "Branded Smartphone"
        )
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(16))
        }
        container.addView(TextView(context).apply {
            text = "Popular Categories to verify:"
            textSize = 12f
            setTextColor(color(R.color.muted_gray))
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, 0, dp(6))
        })

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        suggestions.take(3).forEach { title ->
            row.addView(createChip(title) {
                messageInput.setText("Checking $title. What does the seller need to prove?")
            })
        }
        container.addView(row)

        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        suggestions.drop(3).forEach { title ->
            row2.addView(createChip(title) {
                messageInput.setText("Checking $title. What does the seller need to prove?")
            })
        }
        container.addView(row2)

        chatMessagesContainer.addView(container)
    }

    private fun createChip(title: String, onClick: () -> Unit): View {
        return TextView(context).apply {
            text = title
            textSize = 12f
            setTextColor(color(R.color.text_white))
            background = getDrawable(R.drawable.bg_secondary_action)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun handleSend() {
        val text = messageInput.text.toString().trim()
        val imageBitmap = pendingBitmap
        val imageBase64 = pendingImageBase64

        if (text.isEmpty() && imageBase64 == null) {
            return
        }

        // Add user message to UI
        val userItem = ChatMessageItem(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = text.ifEmpty { "Attached product photo for verification" },
            imageBitmap = imageBitmap
        )
        messages.add(userItem)
        renderMessage(userItem)

        // Clear input and attachment
        messageInput.setText("")
        clearPendingImage()
        scrollToBottom()

        // Show loading
        loadingBar.visibility = View.VISIBLE
        sendButton.isEnabled = false

        if (currentSessionId == null) {
            // First turn: start chat
            analysisService.startChat(
                productImageBase64 = imageBase64,
                productImageMime = "image/jpeg",
                productName = text,
                sellerClaims = text,
                callback = { result ->
                    loadingBar.visibility = View.GONE
                    sendButton.isEnabled = true
                    result.onSuccess { data ->
                        currentSessionId = data.sessionId
                        val aiItem = ChatMessageItem(
                            id = UUID.randomUUID().toString(),
                            isUser = false,
                            text = data.replyText,
                            stageData = data.stage
                        )
                        messages.add(aiItem)
                        renderMessage(aiItem)
                        scrollToBottom()
                    }.onFailure { err ->
                        showErrorBubble(err.message ?: "Could not verify product. Please try again.")
                    }
                }
            )
        } else {
            // Multi-turn: follow-up or evidence submission
            analysisService.sendChatMessage(
                sessionId = currentSessionId!!,
                message = text,
                evidenceImageBase64 = imageBase64,
                evidenceImageMime = "image/jpeg",
                callback = { result ->
                    loadingBar.visibility = View.GONE
                    sendButton.isEnabled = true
                    result.onSuccess { data ->
                        val aiItem = ChatMessageItem(
                            id = UUID.randomUUID().toString(),
                            isUser = false,
                            text = data.replyText,
                            stageData = data.stage
                        )
                        messages.add(aiItem)
                        renderMessage(aiItem)
                        scrollToBottom()
                    }.onFailure { err ->
                        showErrorBubble(err.message ?: "Could not send verification message.")
                    }
                }
            )
        }
    }

    private fun renderMessage(item: ChatMessageItem) {
        val bubbleContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
            gravity = if (item.isUser) Gravity.END else Gravity.START
        }

        val bubbleCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT
            ).apply {
                width = if (item.isUser) ViewGroup.LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT
            }
            background = if (item.isUser) {
                GradientDrawable().apply {
                    setColor(color(R.color.card_navy))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), color(R.color.electric_green))
                }
            } else {
                GradientDrawable().apply {
                    setColor(color(R.color.card_navy))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), color(R.color.border_gray))
                }
            }
        }

        // Header for AI
        if (!item.isUser) {
            val senderLabel = TextView(context).apply {
                text = "🛡️ Scamurai Official Guard"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.electric_green))
                setPadding(0, 0, 0, dp(6))
            }
            bubbleCard.addView(senderLabel)
        }

        // Optional attached image preview
        if (item.imageBitmap != null) {
            val thumb = ImageView(context).apply {
                setImageBitmap(item.imageBitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(220), dp(160)).apply {
                    bottomMargin = dp(8)
                }
                background = getDrawable(R.drawable.bg_image_placeholder)
            }
            bubbleCard.addView(thumb)
        }

        // Text Content
        val textBody = TextView(context).apply {
            text = formatMarkdownBold(item.text)
            textSize = 14f
            setTextColor(color(R.color.text_white))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        bubbleCard.addView(textBody)

        // If this AI turn has official RAG verification metadata, render rich embedded cards!
        if (item.stageData != null) {
            renderEmbeddedStageCards(bubbleCard, item.stageData)
        }

        bubbleContainer.addView(bubbleCard)
        chatMessagesContainer.addView(bubbleContainer)
    }

    private fun renderEmbeddedStageCards(parent: LinearLayout, stage: VerificationStageData) {
        // 1. Official Regulatory Authority Box
        val authCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(color(R.color.midnight_navy))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), color(R.color.accent_blue))
            }
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        }
        authCard.addView(TextView(context).apply {
            text = "🏛️ Official Governing Body"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.accent_blue))
        })
        authCard.addView(TextView(context).apply {
            text = stage.governingBody
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.text_white))
            setPadding(0, dp(2), 0, 0)
        })
        authCard.addView(TextView(context).apply {
            text = "Required Mark: ${stage.requiredCertificateOrMark}"
            textSize = 12f
            setTextColor(if (stage.isMandatory) color(R.color.electric_green) else color(R.color.info_lavender))
            setPadding(0, dp(4), 0, 0)
        })
        if (stage.officialVerificationUrl.isNotBlank()) {
            authCard.addView(TextView(context).apply {
                text = "Verify via: ${stage.officialVerificationUrl}"
                textSize = 11f
                setTextColor(color(R.color.muted_gray))
                setPadding(0, dp(2), 0, 0)
            })
        }
        parent.addView(authCard)

        // 2. Vendor Interrogation Questions Guide
        if (stage.suggestedSellerQuestions.isNotEmpty()) {
            val qCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    setColor(color(R.color.surface_elevated))
                    cornerRadius = dp(8).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            }
            qCard.addView(TextView(context).apply {
                text = "❓ Interrogate the Seller (Ask these right now):"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.warning_amber))
                setPadding(0, 0, 0, dp(6))
            })

            stage.suggestedSellerQuestions.forEachIndexed { idx, q ->
                val qItem = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(4), 0, dp(6))
                }
                qItem.addView(TextView(context).apply {
                    text = "${idx + 1}. \"${q.question}\""
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(color(R.color.text_white))
                })
                qItem.addView(TextView(context).apply {
                    text = "✓ Genuine answer: ${q.expectedGenuineAnswer}"
                    textSize = 12f
                    setTextColor(color(R.color.electric_green))
                    setPadding(0, dp(2), 0, 0)
                })
                qItem.addView(TextView(context).apply {
                    text = "⚠️ Red Flag: ${q.redFlag}"
                    textSize = 12f
                    setTextColor(color(R.color.danger_coral))
                    setPadding(0, dp(2), 0, 0)
                })
                qCard.addView(qItem)
            }
            parent.addView(qCard)
        }

        // 3. Requested Evidence Action Prompt
        if (!stage.requestedEvidencePrompt.isNullOrBlank()) {
            val actionBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    setColor(color(R.color.dark_label))
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), color(R.color.electric_green))
                }
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            }
            actionBox.addView(TextView(context).apply {
                text = "📸 Next Step: Upload Official Proof"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.electric_green))
            })
            actionBox.addView(TextView(context).apply {
                text = stage.requestedEvidencePrompt
                textSize = 12f
                setTextColor(color(R.color.text_white))
                setPadding(0, dp(3), 0, dp(6))
            })
            val snapBtn = Button(context).apply {
                text = "Snap / Select Evidence Photo"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.dark_icon))
                background = getDrawable(R.drawable.bg_primary_action)
                setOnClickListener { launchCamera() }
            }
            actionBox.addView(snapBtn)
            parent.addView(actionBox)
        }

        // 4. Overall Assessment Verdict (if finished or verified)
        if (stage.overallStatus in listOf("VERIFIED", "SUSPICIOUS", "UNVERIFIED")) {
            val verdictBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                val verdictColor = when (stage.overallStatus) {
                    "VERIFIED" -> color(R.color.electric_green)
                    "SUSPICIOUS" -> color(R.color.warning_amber)
                    else -> color(R.color.info_lavender)
                }
                background = GradientDrawable().apply {
                    setColor(color(R.color.midnight_navy))
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(2), verdictColor)
                }
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            }
            verdictBox.addView(TextView(context).apply {
                text = "VERDICT: ${stage.overallStatus}"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(
                    when (stage.overallStatus) {
                        "VERIFIED" -> color(R.color.electric_green)
                        "SUSPICIOUS" -> color(R.color.warning_amber)
                        else -> color(R.color.info_lavender)
                    }
                )
            })
            if (stage.redFlagsDetected.isNotEmpty()) {
                verdictBox.addView(TextView(context).apply {
                    text = "Identified Issues: ${stage.redFlagsDetected.joinToString(" • ")}"
                    textSize = 12f
                    setTextColor(color(R.color.danger_coral))
                    setPadding(0, dp(4), 0, 0)
                })
            }
            parent.addView(verdictBox)
        }
    }

    private fun showErrorBubble(error: String) {
        val errCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(color(R.color.card_navy))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), color(R.color.danger_coral))
            }
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }
        errCard.addView(TextView(context).apply {
            text = "⚠️ Connection Note"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.danger_coral))
        })
        errCard.addView(TextView(context).apply {
            text = error
            textSize = 13f
            setTextColor(color(R.color.text_white))
            setPadding(0, dp(4), 0, 0)
        })
        chatMessagesContainer.addView(errCard)
        scrollToBottom()
    }

    private fun resetChat() {
        currentSessionId = null
        messages.clear()
        chatMessagesContainer.removeAllViews()
        clearPendingImage()
        showWelcomeMessage()
    }

    private fun launchCamera() {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val activity = context as? Activity ?: return
        try {
            activity.startActivityForResult(intent, REQUEST_CAMERA)
        } catch (_: ActivityNotFoundException) {
            showErrorBubble("No camera app found on this device.")
        }
    }

    private fun launchGalleryPicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        val activity = context as? Activity ?: return
        try {
            activity.startActivityForResult(intent, REQUEST_GALLERY)
        } catch (_: ActivityNotFoundException) {
            showErrorBubble("No photo gallery app found on this device.")
        }
    }

    fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK || data == null) return

        when (requestCode) {
            REQUEST_CAMERA -> {
                val bitmap = data.extras?.get("data") as? Bitmap ?: return
                setPendingImage(bitmap)
            }
            REQUEST_GALLERY -> {
                val uri = data.data ?: return
                loadBitmapFromUri(uri)?.let { setPendingImage(it) }
            }
        }
    }

    private fun setPendingImage(bitmap: Bitmap) {
        pendingBitmap = bitmap
        pendingImageBase64 = encodeBitmap(bitmap)
        previewImage.setImageBitmap(bitmap)
        previewBar.visibility = View.VISIBLE
    }

    private fun clearPendingImage() {
        pendingBitmap = null
        pendingImageBase64 = null
        previewImage.setImageDrawable(null)
        previewBar.visibility = View.GONE
    }

    private fun loadBitmapFromUri(uri: Uri): Bitmap? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeBitmap(bitmap: Bitmap): String {
        val scale = min(1f, 1200f / max(bitmap.width, bitmap.height).toFloat())
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun scrollToBottom() {
        chatScrollView.post {
            chatScrollView.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun formatMarkdownBold(text: String): CharSequence {
        // Simple clean replacement for display
        return text.replace("**", "").replace("### ", "")
    }

    private fun dp(value: Int): Int = (value * density).toInt()
    private fun color(resId: Int): Int = resources.getColor(resId)
    private fun getDrawable(resId: Int) = resources.getDrawable(resId, context.theme)

    companion object {
        private const val REQUEST_CAMERA = 2101
        private const val REQUEST_GALLERY = 2102
    }
}
