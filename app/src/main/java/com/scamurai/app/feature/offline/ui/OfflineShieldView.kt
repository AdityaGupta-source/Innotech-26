package com.scamurai.app.feature.offline.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.scamurai.app.R

/**
 * Local-first safety hub. The first version stores guidance-pack availability locally and makes
 * clear that it does not provide live maps, live verification, or current place data offline.
 */
class OfflineShieldView(context: Context) : ScrollView(context) {
    private val density = resources.displayMetrics.density
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val content = LinearLayout(context)
    private val packs = listOf(
        OfflinePack(
            id = "india_safety_essentials",
            title = "India Safety Essentials",
            description = "Emergency guidance, consumer-protection reminders, and Scamurai safety limits.",
            contents = "112 emergency calling guidance • purchase-safety checklist • offline limitations",
            required = true,
        ),
        OfflinePack(
            id = "kashmir_safety_basics",
            title = "Kashmir Safety Basics",
            description = "A small demo destination pack for the hackathon journey.",
            contents = "Emergency guidance • local safety reminders • saved product-check instructions",
            required = false,
        ),
    )

    init {
        setBackgroundColor(color(R.color.midnight_navy))
        isFillViewport = true
        clipToPadding = false
        setPadding(dp(20), dp(22), dp(20), dp(32))
        content.orientation = LinearLayout.VERTICAL
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        render()
    }

    private fun render() {
        content.removeAllViews()
        content.addView(buildBrandHeader())
        content.addView(space(24))
        content.addView(textView("Offline Shield", 30f, R.color.text_white, Typeface.BOLD))
        content.addView(textView(
            "Keep essential safety guidance available when mobile data is unavailable.",
            15f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        })
        content.addView(space(18))
        content.addView(buildStatusCard())
        content.addView(space(14))
        content.addView(buildEmergencyCard())
        content.addView(space(14))
        content.addView(buildIncidentReportCard())
        content.addView(space(18))
        content.addView(textView("Destination packs", 19f, R.color.text_white, Typeface.BOLD))
        content.addView(textView(
            "Packs are local guidance snapshots. They are not live maps, live prices, or live verification.",
            13f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })
        content.addView(space(10))
        packs.forEachIndexed { index, pack ->
            content.addView(buildPackCard(pack))
            if (index != packs.lastIndex) content.addView(space(10))
        }
        content.addView(space(18))
        content.addView(buildGuidanceCard())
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
        row.addView(textView(getString(R.string.app_name), 24f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, start = 14)
        })
        return row
    }

    private fun buildStatusCard(): View = card().apply {
        addView(textView("OFFLINE-READY", 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView(
            "Core safety guidance stays on this device.",
            18f,
            R.color.text_white,
            Typeface.BOLD,
        ).apply { layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10) })
        addView(textView(
            "When offline, Scamurai cannot confirm live prices, current locations, website availability, or a product's authenticity.",
            13f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
    }

    private fun buildEmergencyCard(): View = card().apply {
        addView(textView("Need immediate help?", 18f, R.color.text_white, Typeface.BOLD))
        addView(textView(
            "India's emergency number is 112. The dialer will open so you can review and place the call.",
            13f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
        addView(actionButton("Call 112", R.drawable.ic_offline).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(48), top = 14)
            setOnClickListener { openEmergencyDialer() }
        })
    }

    private fun buildIncidentReportCard(): View {
        val card = card()
        card.addView(textView("Prepare an incident report", 18f, R.color.text_white, Typeface.BOLD))
        card.addView(textView(
            "Demo workflow only. This prepares a local review copy and never submits a real police complaint or FIR.",
            13f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
        val title = editText("Short title, e.g. taxi overcharging", false).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(50), top = 13)
        }
        card.addView(title)
        val type = editText("Incident type: theft, harassment, fraud, or other", false).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(50), top = 8)
        }
        card.addView(type)
        val details = editText("Describe what happened and what help you need", true).apply {
            minHeight = dp(110)
            gravity = Gravity.TOP or Gravity.START
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(116), top = 8)
        }
        card.addView(details)
        val status = textView("", 12f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            visibility = View.GONE
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        }
        card.addView(actionButton("Create demo report", R.drawable.ic_product_check).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(48), top = 12)
            setOnClickListener {
                if (title.text.toString().trim().isBlank() || details.text.toString().trim().isBlank()) {
                    status.visibility = View.VISIBLE
                    status.setTextColor(color(R.color.warning_amber))
                    status.text = "Add a short title and description before creating the demo report."
                    return@setOnClickListener
                }
                val reference = "DEMO-${(System.currentTimeMillis() % 100000).toString().padStart(5, '0')}"
                status.visibility = View.VISIBLE
                status.setTextColor(color(R.color.electric_green))
                status.text = "Reference $reference created locally. No police system was contacted and no real FIR was filed."
            }
        })
        return card
    }

    private fun buildPackCard(pack: OfflinePack): View = card().apply {
        val installed = pack.required || preferences.getBoolean(pack.id, false)
        addView(textView(pack.title, 17f, R.color.text_white, Typeface.BOLD))
        addView(textView(pack.description, 13f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })
        addView(textView("Includes: ${pack.contents}", 12f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        })
        val action = actionButton(if (installed) {
            if (pack.required) "Available on device" else "Remove pack"
        } else "Save for offline use", if (installed) R.drawable.ic_shield else R.drawable.ic_add).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 12)
            isEnabled = !pack.required || installed
            setOnClickListener {
                if (!pack.required) {
                    preferences.edit().putBoolean(pack.id, !installed).apply()
                    render()
                }
            }
        }
        addView(action)
    }

    private fun buildGuidanceCard(): View = card().apply {
        addView(textView("Offline safety reminders", 18f, R.color.text_white, Typeface.BOLD))
        listOf(
            "Use 112 for an immediate emergency when a usable cellular connection is available.",
            "A GPS fix may work without internet, but maps and routing require stored map data.",
            "Show verification timestamps for saved reports; do not describe old results as live checks.",
            "If a pack update fails, keep the last working local copy rather than replacing it with partial data.",
        ).forEach { reminder ->
            addView(textView("•  $reminder", 13f, R.color.muted_gray).apply {
                setLineSpacing(dp(2).toFloat(), 1f)
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
            })
        }
    }

    private fun openEmergencyDialer() {
        try {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))
        } catch (_: Exception) {
            // A missing dialer is not reported as a successful emergency call.
            android.widget.Toast.makeText(context, "No phone dialer is available on this device.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = getDrawable(R.drawable.bg_checker_card)
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    private fun editText(hint: String, multiLine: Boolean): EditText = EditText(context).apply {
        this.hint = hint
        setHintTextColor(color(R.color.muted_gray))
        setTextColor(color(R.color.text_white))
        textSize = 13f
        background = getDrawable(R.drawable.bg_input)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        inputType = if (multiLine) {
            android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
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
        minHeight = dp(46)
        setPadding(dp(8), 0, dp(8), 0)
        getDrawable(iconRes)?.let { icon ->
            icon.setTint(color(R.color.accent_blue))
            setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            compoundDrawablePadding = dp(7)
        }
    }

    private fun textView(value: String, size: Float, colorRes: Int, style: Int = Typeface.NORMAL): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color(colorRes))
            typeface = Typeface.create(Typeface.DEFAULT, style)
            includeFontPadding = false
        }

    private fun space(height: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun marginParams(
        width: Int,
        height: Int,
        top: Int = 0,
        bottom: Int = 0,
        start: Int = 0,
        end: Int = 0,
    ): ViewGroup.MarginLayoutParams = ViewGroup.MarginLayoutParams(width, height).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
        marginStart = dp(start)
        marginEnd = dp(end)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
    private fun color(resource: Int): Int = resources.getColor(resource, context.theme)
    private fun getString(resource: Int): String = resources.getString(resource)
    private fun getDrawable(resource: Int) = resources.getDrawable(resource, context.theme)

    private data class OfflinePack(
        val id: String,
        val title: String,
        val description: String,
        val contents: String,
        val required: Boolean,
    )

    companion object {
        private const val PREFERENCES_NAME = "offline_shield"
    }
}
