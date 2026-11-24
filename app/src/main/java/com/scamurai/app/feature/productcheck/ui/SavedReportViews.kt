package com.scamurai.app.feature.productcheck.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import com.scamurai.app.R
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.productcheck.data.SavedProductReport
import com.scamurai.app.feature.productcheck.data.SavedReportStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Saved checks" list on the launchpad plus a full-screen viewer for one saved report. */
object SavedReportViews {
    private fun formatDate(ms: Long) = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))

    fun statusColor(status: String): Int = when (status.uppercase(Locale.ROOT)) {
        "SUSPICIOUS", "LIKELY_FAKE", "FAKE" -> R.color.danger_coral
        "VERIFIED", "LIKELY_GENUINE" -> R.color.electric_green
        else -> R.color.warning_amber
    }

    fun buildList(context: Context, store: SavedReportStore, onChanged: () -> Unit): View? {
        val reports = store.all()
        if (reports.isEmpty()) return null
        val ui = Ui(context)
        return ui.card().apply {
            addView(ui.title("Saved checks"))
            addView(ui.body("Kept on this phone so you can open them offline."))
            reports.forEach { report ->
                addView(ui.divider())
                val row = ui.row()
                val texts = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = ui.weighted()
                    addView(ui.text(report.productName.ifBlank { "Product check" }, 14f, R.color.text_white, Typeface.BOLD))
                    addView(ui.text("${report.overallStatus.replace('_', ' ')} · ${formatDate(report.savedAt)}", 12f, statusColor(report.overallStatus)).apply {
                        layoutParams = ui.params(top = 4)
                    })
                }
                row.addView(texts)
                row.addView(ui.text("Open ›", 13f, R.color.accent_blue, Typeface.BOLD).apply {
                    setPadding(ui.dp(10), ui.dp(8), 0, ui.dp(8))
                })
                row.isClickable = true
                row.setOnClickListener { show(context, report, store, onChanged) }
                addView(row)
            }
        }
    }

    fun show(context: Context, report: SavedProductReport, store: SavedReportStore, onChanged: () -> Unit) {
        val ui = Ui(context)
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(18), ui.dp(22), ui.dp(18), ui.dp(32))
        }
        content.addView(ui.text("‹  Back", 14f, R.color.accent_blue, Typeface.BOLD).apply {
            setPadding(0, ui.dp(4), ui.dp(12), ui.dp(8))
            setOnClickListener { dialog.dismiss() }
        })
        content.addView(ui.text(report.productName.ifBlank { "Product check" }, 22f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = ui.params(top = 6)
        })
        content.addView(ui.banner(
            "Saved copy from ${formatDate(report.savedAt)}. This was not checked again — the seller, product or official records may have changed.",
            R.color.warning_amber,
        ))
        content.addView(ui.card().apply {
            addView(ui.label("Result when saved", top = 0))
            addView(ui.text(report.overallStatus.replace('_', ' '), 18f, statusColor(report.overallStatus), Typeface.BOLD).apply {
                layoutParams = ui.params(top = 6)
            })
            if (report.sellerClaims.isNotBlank()) {
                addView(ui.label("Seller claimed"))
                addView(ui.body(report.sellerClaims, R.color.text_white, top = 4))
            }
            if (report.governingBody.isNotBlank()) {
                addView(ui.label("Official body"))
                addView(ui.body(report.governingBody, R.color.text_white, top = 4))
            }
            if (report.requiredMark.isNotBlank()) {
                addView(ui.label("Mark or certificate to look for"))
                addView(ui.body(report.requiredMark, R.color.text_white, top = 4))
            }
            if (report.verificationUrl.isNotBlank()) {
                addView(ui.label("Official check"))
                addView(ui.body(report.verificationUrl, R.color.accent_blue, top = 4))
            }
            if (report.redFlags.isNotEmpty()) {
                addView(ui.label("Red flags noticed"))
                report.redFlags.forEach { addView(ui.body("⚠  $it", R.color.danger_coral, top = 4)) }
            }
        })
        content.addView(ui.card().apply {
            addView(ui.title("Conversation"))
            report.transcript.forEach { turn ->
                addView(ui.label(if (turn.isUser) "You" else "Scamurai"))
                addView(ui.body(turn.text, R.color.text_white, top = 4))
            }
        })
        content.addView(ui.button("Delete this saved check").apply {
            setOnClickListener {
                store.delete(report.id)
                onChanged()
                dialog.dismiss()
            }
        })
        val scroll = ScrollView(context).apply {
            setBackgroundColor(ui.color(R.color.midnight_navy))
            addView(content)
        }
        dialog.setContentView(scroll, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dialog.window?.setBackgroundDrawable(ColorDrawable(ui.color(R.color.midnight_navy)))
        dialog.show()
    }

    /** Rounded "Save" pill for the chat header. */
    fun saveChipBackground(ui: Ui): GradientDrawable = GradientDrawable().apply {
        setColor(ui.color(R.color.electric_green))
        cornerRadius = ui.dp(14).toFloat()
    }
}
