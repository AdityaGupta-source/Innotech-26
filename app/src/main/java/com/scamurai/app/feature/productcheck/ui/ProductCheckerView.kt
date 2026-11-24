package com.scamurai.app.feature.productcheck.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.scamurai.app.R
import android.widget.Toast
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.productcheck.data.SavedProductReport
import com.scamurai.app.feature.productcheck.data.SavedReportStore
import com.scamurai.app.feature.productcheck.data.SavedTurn
import com.scamurai.app.feature.productcheck.domain.ProductAnalysisService
import com.scamurai.app.feature.productcheck.domain.model.*
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Clean Launchpad transitioning to RAG-powered Conversational Authenticity Guard.
 * Displays expandable FAQ-style seller interrogation questions separated into rectangular cards above the chat.
 */
class ProductCheckerView(
    context: Context,
    private val analysisService: ProductAnalysisService
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    // Two main view modes
    private lateinit var launchpadView: ScrollView
    private lateinit var chatContainerView: LinearLayout

    // Launchpad fields
    private lateinit var launchpadProductName: EditText
    private lateinit var launchpadSellerClaims: EditText
    private lateinit var launchpadPhotoPreview: ImageView
    private lateinit var launchpadPhotoStatus: TextView
    private lateinit var launchpadStartBtn: Button
    private lateinit var launchpadLoadingBar: ProgressBar
    private lateinit var launchpadErrorText: TextView

    private var initialProductBitmap: Bitmap? = null
    private var initialProductBase64: String? = null

    // Chat fields
    private var currentSessionId: String? = null
    private var currentProductName = ""
    private var currentSellerClaims = ""
    private val reportStore = SavedReportStore(context)
    private val savedReportsContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val chatMessages = mutableListOf<ChatMessageItem>()

    private lateinit var chatHeaderTitle: TextView
    private lateinit var faqQuestionsSection: LinearLayout
    private lateinit var faqQuestionsContainer: LinearLayout
    private lateinit var officialStandardSection: LinearLayout
    private lateinit var officialAuthorityText: TextView
    private lateinit var officialMarkText: TextView
    private lateinit var officialPortalText: TextView

    private lateinit var chatScrollView: ScrollView
    private lateinit var chatMessagesList: LinearLayout
    private lateinit var chatPreviewBar: LinearLayout
    private lateinit var chatPreviewImage: ImageView
    private lateinit var chatMessageInput: EditText
    private lateinit var chatSendBtn: FrameLayout
    private lateinit var chatLoadingBar: ProgressBar
    private lateinit var chatLoadingText: TextView

    private var chatPendingBitmap: Bitmap? = null
    private var chatRequestInFlight = false
    private var loadingStatusRunnable: Runnable? = null
    private var chatPendingBase64: String? = null

    init {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(color(R.color.midnight_navy))
        buildViews()
        showLaunchpad()
    }

    private fun buildViews() {
        // Build Screen 1: Clean Launchpad
        launchpadView = buildLaunchpad()
        addView(launchpadView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // Build Screen 2: Interactive Chat with FAQ Questions
        chatContainerView = buildChatView()
        chatContainerView.visibility = View.GONE
        addView(chatContainerView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // SCREEN 1: CLEAN LAUNCHPAD
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildLaunchpad(): ScrollView {
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(dp(20), dp(22), dp(20), dp(32))
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        // Brand Banner
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = ImageView(context).apply {
            setImageResource(R.drawable.ic_shield)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = getDrawable(R.drawable.bg_shield_badge)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        header.addView(badge)

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
            }
        }
        titleCol.addView(TextView(context).apply {
            text = "Scamurai Authenticity"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.text_white))
        })
        titleCol.addView(TextView(context).apply {
            text = "OFFICIAL REGULATORY SHIELD"
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.electric_green))
            letterSpacing = 0.12f
            setPadding(0, dp(3), 0, 0)
        })
        header.addView(titleCol)
        content.addView(header)

        content.addView(space(24))

        // Headline
        content.addView(TextView(context).apply {
            text = "Verify Before You Buy"
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.text_white))
        })
        content.addView(TextView(context).apply {
            text = "Check any product against official government and industry standards. Discover required certifications, test methods, and questions to ask the vendor."
            textSize = 14f
            setTextColor(color(R.color.muted_gray))
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, dp(8), 0, dp(20))
        })

        // Main Input Card
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.bg_checker_card)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        // Product Name Input
        card.addView(fieldLabel("WHAT ARE YOU BUYING?"))
        launchpadProductName = EditText(context).apply {
            hint = "e.g. Kashmiri Pashmina, Nike Shoes, Gold Bangle..."
            setHintTextColor(color(R.color.muted_gray))
            setTextColor(color(R.color.text_white))
            textSize = 14f
            background = getDrawable(R.drawable.bg_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
                bottomMargin = dp(14)
            }
        }
        card.addView(launchpadProductName)

        // Seller Claims Input
        card.addView(fieldLabel("SELLER'S CLAIMS & PRICE (OPTIONAL)"))
        launchpadSellerClaims = EditText(context).apply {
            hint = "e.g. Seller claims 100% pure Cashmere for ₹2,500"
            setHintTextColor(color(R.color.muted_gray))
            setTextColor(color(R.color.text_white))
            textSize = 14f
            background = getDrawable(R.drawable.bg_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            maxLines = 3
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
                bottomMargin = dp(16)
            }
        }
        card.addView(launchpadSellerClaims)

        // Photo Upload Area
        card.addView(fieldLabel("PRODUCT PHOTO (RECOMMENDED)"))
        launchpadPhotoPreview = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = getDrawable(R.drawable.bg_image_placeholder)
            setImageResource(R.drawable.ic_image)
            setColorFilter(color(R.color.muted_gray))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(150)).apply {
                topMargin = dp(8)
            }
        }
        card.addView(launchpadPhotoPreview)

        launchpadPhotoStatus = TextView(context).apply {
            text = "No photo selected yet"
            textSize = 12f
            setTextColor(color(R.color.muted_gray))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(10))
        }
        card.addView(launchpadPhotoStatus)

        // Camera / Gallery Buttons
        val photoBtnsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        val takePhotoBtn = Button(context).apply {
            text = "Take Photo"
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.text_white))
            background = getDrawable(R.drawable.bg_secondary_action)
            val icon = getDrawable(R.drawable.ic_camera)
            icon?.setTint(color(R.color.electric_green))
            setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            compoundDrawablePadding = dp(6)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { launchCamera(REQUEST_LAUNCHPAD_CAMERA) }
        }
        val galleryBtn = Button(context).apply {
            text = "Pick Image"
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.text_white))
            background = getDrawable(R.drawable.bg_secondary_action)
            val icon = getDrawable(R.drawable.ic_image)
            icon?.setTint(color(R.color.accent_blue))
            setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            compoundDrawablePadding = dp(6)
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener { launchGalleryPicker(REQUEST_LAUNCHPAD_GALLERY) }
        }
        photoBtnsRow.addView(takePhotoBtn)
        photoBtnsRow.addView(galleryBtn)
        card.addView(photoBtnsRow)

        content.addView(card)

        content.addView(space(18))

        // Loading bar
        launchpadLoadingBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(6))
        }
        content.addView(launchpadLoadingBar)

        // Error text
        launchpadErrorText = TextView(context).apply {
            textSize = 13f
            setTextColor(color(R.color.danger_coral))
            visibility = View.GONE
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        content.addView(launchpadErrorText)

        // Start Authenticity Check Button
        launchpadStartBtn = Button(context).apply {
            text = "Start Authenticity Check"
            isAllCaps = false
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.dark_icon))
            background = getDrawable(R.drawable.bg_primary_action)
            val icon = getDrawable(R.drawable.ic_product_check)
            icon?.setColorFilter(color(R.color.dark_icon), PorterDuff.Mode.SRC_IN)
            setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            compoundDrawablePadding = dp(8)
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(52)).apply {
                topMargin = dp(8)
            }
            setOnClickListener { handleStartCheck() }
        }
        content.addView(launchpadStartBtn)
        content.addView(savedReportsContainer)

        scroll.addView(content)
        return scroll
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // SCREEN 2: INTERACTIVE CHAT WITH EXPANDABLE FAQ QUESTIONS
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildChatView(): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        // Chat Header with Back button and Product Name
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(color(R.color.navy_navigation))
        }

        val backBtn = TextView(context).apply {
            text = "← New Check"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.accent_blue))
            background = getDrawable(R.drawable.bg_secondary_action)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { showLaunchpad() }
        }
        header.addView(backBtn)

        chatHeaderTitle = TextView(context).apply {
            text = "Authenticity Guard"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.text_white))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
                marginEnd = dp(10)
            }
        }
        header.addView(chatHeaderTitle)
        header.addView(TextView(context).apply {
            text = "Save"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.dark_icon))
            background = SavedReportViews.saveChipBackground(Ui(context))
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = "Save this check for offline viewing"
            setOnClickListener { saveCurrentReport() }
        })
        root.addView(header)

        // Scrollable Chat area containing FAQ Questions Accordion + Official Standard + Chat Messages
        chatScrollView = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(dp(16), dp(10), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val scrollContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        // 1. TOP SECTION: Expandable FAQ Questions Accordion
        faqQuestionsSection = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(14)
            }
        }
        faqQuestionsSection.addView(TextView(context).apply {
            text = "❓ Questions to Ask the Seller (Tap to expand)"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.warning_amber))
            setPadding(0, 0, 0, dp(8))
        })
        faqQuestionsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        faqQuestionsSection.addView(faqQuestionsContainer)
        scrollContent.addView(faqQuestionsSection)

        // 2. MIDDLE SECTION: Official Regulatory Standard Card
        officialStandardSection = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(color(R.color.card_navy))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), color(R.color.accent_blue))
            }
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(14)
            }
        }
        officialStandardSection.addView(TextView(context).apply {
            text = "🏛️ Official Regulatory Standard (RAG Grounded)"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.accent_blue))
        })
        officialAuthorityText = TextView(context).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.text_white))
            setPadding(0, dp(4), 0, 0)
        }
        officialStandardSection.addView(officialAuthorityText)
        officialMarkText = TextView(context).apply {
            textSize = 12f
            setTextColor(color(R.color.electric_green))
            setPadding(0, dp(2), 0, 0)
        }
        officialStandardSection.addView(officialMarkText)
        officialPortalText = TextView(context).apply {
            textSize = 11f
            setTextColor(color(R.color.muted_gray))
            setPadding(0, dp(3), 0, 0)
        }
        officialStandardSection.addView(officialPortalText)
        scrollContent.addView(officialStandardSection)

        // 3. BOTTOM SECTION: Chat Messages List
        chatMessagesList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        scrollContent.addView(chatMessagesList)

        chatScrollView.addView(scrollContent)
        root.addView(chatScrollView)

        // Pending Attachment bar in chat
        chatPreviewBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setBackgroundColor(color(R.color.card_navy))
        }
        chatPreviewImage = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = getDrawable(R.drawable.bg_image_placeholder)
        }
        chatPreviewBar.addView(chatPreviewImage)
        val attachLabel = TextView(context).apply {
            text = "Evidence attached"
            textSize = 12f
            setTextColor(color(R.color.electric_green))
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
        }
        chatPreviewBar.addView(attachLabel)
        val removeAttachBtn = TextView(context).apply {
            text = "✕"
            textSize = 16f
            setTextColor(color(R.color.muted_gray))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            isClickable = true
            setOnClickListener { clearChatAttachment() }
        }
        chatPreviewBar.addView(removeAttachBtn)
        root.addView(chatPreviewBar)

        // Chat Loading Bar and a small status message so a slow AI response does not
        // look like a frozen screen.
        chatLoadingBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(4))
        }
        root.addView(chatLoadingBar)
        chatLoadingText = TextView(context).apply {
            text = "Checking your message…"
            textSize = 12f
            setTextColor(color(R.color.muted_gray))
            setPadding(dp(14), dp(5), dp(14), dp(5))
            visibility = View.GONE
        }
        root.addView(chatLoadingText)

        // Bottom Input Row
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(10))
            setBackgroundColor(color(R.color.card_navy))
        }

        val cameraBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_camera)
            setColorFilter(color(R.color.electric_green), PorterDuff.Mode.SRC_IN)
            background = getDrawable(R.drawable.bg_nav_item)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setOnClickListener { launchCamera(REQUEST_CHAT_CAMERA) }
        }
        inputRow.addView(cameraBtn)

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
            setOnClickListener { launchGalleryPicker(REQUEST_CHAT_GALLERY) }
        }
        inputRow.addView(galleryBtn)

        chatMessageInput = EditText(context).apply {
            hint = "Ask a follow-up question..."
            setHintTextColor(color(R.color.muted_gray))
            setTextColor(color(R.color.text_white))
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
            gravity = Gravity.TOP
            minLines = 1
            maxLines = 4
            setHorizontallyScrolling(false)
            background = getDrawable(R.drawable.bg_input)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
            setOnEditorActionListener { _, actionId, event ->
                val sendFromKeyboard = actionId == EditorInfo.IME_ACTION_SEND ||
                    (event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                        event.isShiftPressed.not())
                if (sendFromKeyboard && !chatRequestInFlight) {
                    handleSendChatMessage()
                    true
                } else {
                    false
                }
            }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    // Ensure the chat scrolls to the bottom so the input is visible above the keyboard
                    postDelayed({
                        scrollChatToBottom()
                    }, 200)
                }
            }
        }
        inputRow.addView(chatMessageInput)

        chatSendBtn = FrameLayout(context).apply {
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
            setOnClickListener { handleSendChatMessage() }
        }
        inputRow.addView(chatSendBtn)

        root.addView(inputRow)
        return root
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // TRANSITIONS & FLOW
    // ─────────────────────────────────────────────────────────────────────────────

    private fun showLaunchpad() {
        launchpadView.visibility = View.VISIBLE
        chatContainerView.visibility = View.GONE
        launchpadLoadingBar.visibility = View.GONE
        launchpadErrorText.visibility = View.GONE
        launchpadStartBtn.isEnabled = true
        setChatLoading(false)
        refreshSavedReports()
    }

    /** Called when the tab is shown so the saved-checks list reflects changes made elsewhere. */
    fun onTabShown() = refreshSavedReports()

    private fun refreshSavedReports() {
        savedReportsContainer.removeAllViews()
        SavedReportViews.buildList(context, reportStore) { refreshSavedReports() }?.let { savedReportsContainer.addView(it) }
    }

    private fun saveCurrentReport() {
        val sessionId = currentSessionId
        if (sessionId == null || chatMessages.isEmpty()) {
            Toast.makeText(context, "Start a check before saving it.", Toast.LENGTH_SHORT).show()
            return
        }
        val stage = chatMessages.lastOrNull { it.stageData != null }?.stageData
        reportStore.save(
            SavedProductReport(
                id = sessionId,
                productName = currentProductName,
                sellerClaims = currentSellerClaims,
                savedAt = System.currentTimeMillis(),
                overallStatus = stage?.overallStatus ?: "UNVERIFIED",
                governingBody = stage?.governingBody.orEmpty(),
                requiredMark = stage?.requiredCertificateOrMark.orEmpty(),
                verificationUrl = stage?.officialVerificationUrl.orEmpty(),
                redFlags = chatMessages.mapNotNull { it.stageData }.flatMap { it.redFlagsDetected }.distinct(),
                transcript = chatMessages.map { SavedTurn(it.isUser, it.text) },
            )
        )
        Toast.makeText(context, "Saved. You can open it offline from the Check tab.", Toast.LENGTH_SHORT).show()
    }

    private fun showChatScreen(productTitle: String) {
        launchpadView.visibility = View.GONE
        chatContainerView.visibility = View.VISIBLE
        chatHeaderTitle.text = if (productTitle.isNotBlank()) "Checking: $productTitle" else "Authenticity Guard"
    }

    private fun handleStartCheck() {
        val productName = launchpadProductName.text.toString().trim()
        val sellerClaims = launchpadSellerClaims.text.toString().trim()
        val imageBase64 = initialProductBase64

        if (productName.isEmpty() && imageBase64 == null) {
            launchpadErrorText.text = "Please enter what you are buying or attach a photo."
            launchpadErrorText.visibility = View.VISIBLE
            return
        }

        launchpadErrorText.visibility = View.GONE
        launchpadLoadingBar.visibility = View.VISIBLE
        launchpadStartBtn.isEnabled = false

        // Clear existing chat state
        currentSessionId = null
        currentProductName = productName
        currentSellerClaims = sellerClaims
        chatMessages.clear()
        chatMessagesList.removeAllViews()
        faqQuestionsContainer.removeAllViews()
        faqQuestionsSection.visibility = View.GONE
        officialStandardSection.visibility = View.GONE

        // Call backend API
        analysisService.startChat(
            productImageBase64 = imageBase64,
            productImageMime = "image/jpeg",
            productName = productName,
            sellerClaims = sellerClaims,
            callback = { result ->
                launchpadLoadingBar.visibility = View.GONE
                launchpadStartBtn.isEnabled = true

                result.onSuccess { data ->
                    currentSessionId = data.sessionId
                    showChatScreen(productName)

                    // 1. Populate Expandable FAQ Questions Accordion
                    renderFaqQuestions(data.stage.suggestedSellerQuestions)

                    // 2. Populate Official Regulatory Standard Card
                    renderOfficialStandard(data.stage)

                    // 3. Render initial User message
                    val userMsg = ChatMessageItem(
                        id = UUID.randomUUID().toString(),
                        isUser = true,
                        text = "Checking: $productName. Claims: ${sellerClaims.ifEmpty { "None specified" }}",
                        imageBitmap = initialProductBitmap
                    )
                    chatMessages.add(userMsg)
                    renderChatMessage(userMsg)

                    // 4. Render initial AI analysis response
                    val aiMsg = ChatMessageItem(
                        id = UUID.randomUUID().toString(),
                        isUser = false,
                        text = data.replyText,
                        stageData = data.stage
                    )
                    chatMessages.add(aiMsg)
                    renderChatMessage(aiMsg)

                    scrollChatToBottom()
                }.onFailure { err ->
                    launchpadErrorText.text = err.message ?: "Analysis service error. Try again."
                    launchpadErrorText.visibility = View.VISIBLE
                }
            }
        )
    }

    /**
     * Renders FAQ-style seller questions separated into individual rectangular cards.
     * Tapping on each rectangle expands/collapses the genuine answer and red flags.
     */
    private fun renderFaqQuestions(questions: List<SellerInterrogationQuestion>) {
        faqQuestionsContainer.removeAllViews()
        if (questions.isEmpty()) {
            faqQuestionsSection.visibility = View.GONE
            return
        }

        faqQuestionsSection.visibility = View.VISIBLE

        questions.forEachIndexed { index, q ->
            // Individual question rectangle
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(color(R.color.surface_elevated))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), color(R.color.border_gray))
                }
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }

            // Clickable Header Row: Question + Chevron Arrow
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
            }

            val questionText = TextView(context).apply {
                text = "${index + 1}. \"${q.question}\""
                textSize = 13.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.text_white))
                layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            headerRow.addView(questionText)

            val chevron = TextView(context).apply {
                text = "▼"
                textSize = 11f
                setTextColor(color(R.color.muted_gray))
                setPadding(dp(8), 0, dp(4), 0)
            }
            headerRow.addView(chevron)
            card.addView(headerRow)

            // Expandable Content Container (Initially GONE)
            val expandableContent = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(0, dp(10), 0, dp(2))
            }

            // Expected Genuine Answer
            val genuineRow = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(color(R.color.midnight_navy))
                    cornerRadius = dp(6).toFloat()
                }
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            }
            genuineRow.addView(TextView(context).apply {
                text = "✓ Expected Genuine Answer"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.electric_green))
            })
            genuineRow.addView(TextView(context).apply {
                text = q.expectedGenuineAnswer
                textSize = 12f
                setTextColor(color(R.color.text_white))
                setPadding(0, dp(2), 0, 0)
            })
            expandableContent.addView(genuineRow)

            // Red Flag Warning Signs
            val redFlagRow = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(color(R.color.midnight_navy))
                    cornerRadius = dp(6).toFloat()
                }
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                }
            }
            redFlagRow.addView(TextView(context).apply {
                text = "⚠️ Red Flag / Misrepresentation"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.danger_coral))
            })
            redFlagRow.addView(TextView(context).apply {
                text = q.redFlag
                textSize = 12f
                setTextColor(color(R.color.text_white))
                setPadding(0, dp(2), 0, 0)
            })
            expandableContent.addView(redFlagRow)

            card.addView(expandableContent)

            // Toggle Expand / Collapse on tap
            headerRow.setOnClickListener {
                if (expandableContent.visibility == View.VISIBLE) {
                    expandableContent.visibility = View.GONE
                    chevron.text = "▼"
                    chevron.setTextColor(color(R.color.muted_gray))
                } else {
                    expandableContent.visibility = View.VISIBLE
                    chevron.text = "▲"
                    chevron.setTextColor(color(R.color.electric_green))
                }
            }

            faqQuestionsContainer.addView(card)
        }
    }

    private fun renderOfficialStandard(stage: VerificationStageData) {
        if (stage.governingBody.isBlank()) {
            officialStandardSection.visibility = View.GONE
            return
        }
        officialStandardSection.visibility = View.VISIBLE
        officialAuthorityText.text = "Authority: ${stage.governingBody}"
        officialMarkText.text = "Required Mark: ${stage.requiredCertificateOrMark} (${if (stage.isMandatory) "Mandatory by Law" else "Voluntary / Artisanal"})"
        officialPortalText.text = if (stage.officialVerificationUrl.isNotBlank()) "Portal / App: ${stage.officialVerificationUrl}" else ""
    }

    private fun handleSendChatMessage() {
        val text = chatMessageInput.text.toString().trim()
        val imageBitmap = chatPendingBitmap
        val imageBase64 = chatPendingBase64

        if (text.isEmpty() && imageBase64 == null) return
        val sessionId = currentSessionId ?: return

        val userItem = ChatMessageItem(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = text.ifEmpty { "Uploaded supporting evidence" },
            imageBitmap = imageBitmap
        )
        chatMessages.add(userItem)
        renderChatMessage(userItem)

        chatMessageInput.setText("")
        clearChatAttachment()
        scrollChatToBottom()

        setChatLoading(true)

        analysisService.sendChatMessage(
            sessionId = sessionId,
            message = text,
            evidenceImageBase64 = imageBase64,
            evidenceImageMime = "image/jpeg",
            callback = { result ->
                setChatLoading(false)

                result.onSuccess { data ->
                    val aiItem = ChatMessageItem(
                        id = UUID.randomUUID().toString(),
                        isUser = false,
                        text = data.replyText,
                        stageData = data.stage
                    )
                    chatMessages.add(aiItem)
                    renderChatMessage(aiItem)
                    scrollChatToBottom()
                }.onFailure { err ->
                    showChatError(err.message ?: "Message failed to send.")
                }
            }
        )
    }

    private fun renderChatMessage(item: ChatMessageItem) {
        val bubbleContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(6)
            }
            gravity = if (item.isUser) Gravity.END else Gravity.START
        }

        val bubbleCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                if (item.isUser) ViewGroup.LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT
            )
            background = if (item.isUser) {
                GradientDrawable().apply {
                    setColor(color(R.color.input_navy))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), color(R.color.electric_green))
                }
            } else {
                GradientDrawable().apply {
                    setColor(color(R.color.card_navy))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), color(R.color.border_gray))
                }
            }
        }

        if (!item.isUser) {
            bubbleCard.addView(TextView(context).apply {
                text = "🛡️ Scamurai Guard"
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.electric_green))
                setPadding(0, 0, 0, dp(4))
            })
        }

        if (item.imageBitmap != null) {
            bubbleCard.addView(ImageView(context).apply {
                setImageBitmap(item.imageBitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(220), dp(150)).apply {
                    bottomMargin = dp(8)
                }
                background = getDrawable(R.drawable.bg_image_placeholder)
            })
        }

        bubbleCard.addView(TextView(context).apply {
            text = formatText(item.text)
            textSize = 13.5f
            setTextColor(color(R.color.text_white))
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        // Embedded verdict if assessment reached
        if (item.stageData?.overallStatus in listOf("VERIFIED", "SUSPICIOUS", "UNVERIFIED")) {
            val status = item.stageData!!.overallStatus
            val verdictColor = when (status) {
                "VERIFIED" -> color(R.color.electric_green)
                "SUSPICIOUS" -> color(R.color.warning_amber)
                else -> color(R.color.info_lavender)
            }
            val verdictBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = GradientDrawable().apply {
                    setColor(color(R.color.midnight_navy))
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(2), verdictColor)
                }
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(8)
                }
            }
            verdictBox.addView(TextView(context).apply {
                text = "VERDICT: $status"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(verdictColor)
            })
            bubbleCard.addView(verdictBox)
        }

        bubbleContainer.addView(bubbleCard)
        chatMessagesList.addView(bubbleContainer)
    }

    private fun setChatLoading(isLoading: Boolean) {
        chatRequestInFlight = isLoading
        chatLoadingBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        chatLoadingText.visibility = if (isLoading) View.VISIBLE else View.GONE
        chatSendBtn.isEnabled = !isLoading
        chatSendBtn.alpha = if (isLoading) 0.55f else 1f
        chatMessageInput.isEnabled = !isLoading

        loadingStatusRunnable?.let(mainHandler::removeCallbacks)
        loadingStatusRunnable = null
        if (isLoading) {
            chatLoadingText.text = "Sending request to Scamurai Guard..."
            loadingStatusRunnable = Runnable {
                if (chatRequestInFlight) {
                    chatLoadingText.text = "Fetching official standards & analyzing data..."
                }
                mainHandler.postDelayed(loadingStatusRunnable!!, 8_000)
            }.also { mainHandler.postDelayed(it, 8_000) }
        }
    }

    private fun showChatError(message: String) {
        val errCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(color(R.color.card_navy))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), color(R.color.danger_coral))
            }
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }
        errCard.addView(TextView(context).apply {
            text = "⚠️ $message"
            textSize = 12.5f
            setTextColor(color(R.color.danger_coral))
        })
        chatMessagesList.addView(errCard)
        scrollChatToBottom()
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // CAMERA & GALLERY INTEGRATION
    // ─────────────────────────────────────────────────────────────────────────────

    private fun launchCamera(requestCode: Int) {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val activity = context as? Activity ?: return
        try {
            activity.startActivityForResult(intent, requestCode)
        } catch (_: ActivityNotFoundException) {
            if (launchpadView.visibility == View.VISIBLE) {
                launchpadErrorText.text = "No camera application found."
                launchpadErrorText.visibility = View.VISIBLE
            } else {
                showChatError("No camera application found.")
            }
        }
    }

    private fun launchGalleryPicker(requestCode: Int) {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        val activity = context as? Activity ?: return
        try {
            activity.startActivityForResult(intent, requestCode)
        } catch (_: ActivityNotFoundException) {
            if (launchpadView.visibility == View.VISIBLE) {
                launchpadErrorText.text = "No gallery application found."
                launchpadErrorText.visibility = View.VISIBLE
            } else {
                showChatError("No gallery application found.")
            }
        }
    }

    fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK || data == null) return

        when (requestCode) {
            REQUEST_LAUNCHPAD_CAMERA -> {
                val bitmap = data.extras?.get("data") as? Bitmap ?: return
                setLaunchpadPhoto(bitmap)
            }
            REQUEST_LAUNCHPAD_GALLERY -> {
                val uri = data.data ?: return
                loadBitmapFromUri(uri)?.let { setLaunchpadPhoto(it) }
            }
            REQUEST_CHAT_CAMERA -> {
                val bitmap = data.extras?.get("data") as? Bitmap ?: return
                setChatAttachment(bitmap)
            }
            REQUEST_CHAT_GALLERY -> {
                val uri = data.data ?: return
                loadBitmapFromUri(uri)?.let { setChatAttachment(it) }
            }
        }
    }

    private fun setLaunchpadPhoto(bitmap: Bitmap) {
        initialProductBitmap = bitmap
        initialProductBase64 = encodeBitmap(bitmap)
        launchpadPhotoPreview.setImageBitmap(bitmap)
        launchpadPhotoStatus.text = "✓ Photo attached"
        launchpadPhotoStatus.setTextColor(color(R.color.electric_green))
    }

    private fun setChatAttachment(bitmap: Bitmap) {
        chatPendingBitmap = bitmap
        chatPendingBase64 = encodeBitmap(bitmap)
        chatPreviewImage.setImageBitmap(bitmap)
        chatPreviewBar.visibility = View.VISIBLE
    }

    private fun clearChatAttachment() {
        chatPendingBitmap = null
        chatPendingBase64 = null
        chatPreviewImage.setImageDrawable(null)
        chatPreviewBar.visibility = View.GONE
    }

    private fun loadBitmapFromUri(uri: Uri): Bitmap? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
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

    private fun scrollChatToBottom() {
        chatScrollView.post { chatScrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun formatText(text: String): String {
        return text.replace("**", "").replace("### ", "")
    }

    private fun fieldLabel(title: String): TextView = TextView(context).apply {
        text = title
        textSize = 11.5f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color(R.color.accent_blue))
        letterSpacing = 0.04f
    }

    private fun space(h: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun dp(value: Int): Int = (value * density).toInt()
    private fun color(resId: Int): Int = resources.getColor(resId)
    private fun getDrawable(resId: Int) = resources.getDrawable(resId, context.theme)

    companion object {
        private const val REQUEST_LAUNCHPAD_CAMERA = 2101
        private const val REQUEST_LAUNCHPAD_GALLERY = 2102
        private const val REQUEST_CHAT_CAMERA = 2103
        private const val REQUEST_CHAT_GALLERY = 2104
    }
}
