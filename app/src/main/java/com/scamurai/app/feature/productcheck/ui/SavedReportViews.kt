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
import com.scamurai.app.core.ui.SceneArt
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
        "SUSPICIOUS", "LIKELY_FAKE", "FAKE" -> R.color.danger
        "VERIFIED", "LIKELY_GENUINE", "GENUINE" -> R.color.success
        else -> R.color.caution
    }

    fun buildList(context: Context, store: SavedReportStore, onChanged: () -> Unit): View? {
        val reports = store.all()
        if (reports.isEmpty()) return null
        val ui = Ui(context)
        return ui.column().apply {
            addView(ui.label("Recent · saved offline", top = 26))
            addView(ui.column().apply {
                background = ui.rounded(R.color.surface, 18, R.color.hairline)
                setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(2))
                layoutParams = ui.params(top = 10)
                reports.forEachIndexed { index, report ->
                    if (index > 0) addView(View(context).apply { setBackgroundColor(ui.color(R.color.hairline)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(1)))
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding(0, ui.dp(10), 0, ui.dp(10))
                        contentDescription = "${report.productName}, ${statusLabel(report.overallStatus)}"
                        ui.pressable(this, 12)
                        setOnClickListener { show(context, report, store, onChanged) }
                        val art = SceneArt.forProduct(report.productName + " " + report.sellerClaims)
                        if (art != null) addView(ui.scene(art, 48, radius = 12).apply { layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)) })
                        else addView(ui.iconTile(R.drawable.ic2_shield_check, R.color.brand, size = 48, tileRes = R.color.brand_tint))
                        addView(ui.column().apply {
                            layoutParams = ui.weighted(start = 12)
                            addView(ui.text(report.productName.ifBlank { "Product check" }, 14.5f, R.color.ink, Typeface.BOLD))
                            addView(ui.text(SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(report.savedAt)), 12f, R.color.ink_muted).apply { setPadding(0, ui.dp(2), 0, 0) })
                        })
                        addView(ui.pill(statusLabel(report.overallStatus), statusColor(report.overallStatus)))
                    })
                }
            })
        }
    }

    fun statusLabel(status: String): String =
        status.replace('_', ' ').lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }

    fun show(context: Context, report: SavedProductReport, store: SavedReportStore, onChanged: () -> Unit) {
        val ui = Ui(context)
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(40))
        }
        content.addView(ui.text("‹  Back", 14f, R.color.link, Typeface.BOLD).apply {
            setPadding(0, ui.dp(4), ui.dp(12), ui.dp(8))
            setOnClickListener { dialog.dismiss() }
        })
        content.addView(ui.display(report.productName.ifBlank { "Product check" }))
        content.addView(ui.banner(
            "Saved copy from ${formatDate(report.savedAt)}. This was not checked again — the seller, product or official records may have changed.",
            R.color.caution,
        ))
        content.addView(ui.card().apply {
            addView(ui.label("Result when saved", top = 0))
            addView(ui.text(report.overallStatus.replace('_', ' '), 18f, statusColor(report.overallStatus), Typeface.BOLD).apply {
                layoutParams = ui.params(top = 6)
            })
            if (report.sellerClaims.isNotBlank()) {
                addView(ui.label("Seller claimed"))
                addView(ui.body(report.sellerClaims, R.color.ink, top = 4))
            }
            if (report.governingBody.isNotBlank()) {
                addView(ui.label("Official body"))
                addView(ui.body(report.governingBody, R.color.ink, top = 4))
            }
            if (report.requiredMark.isNotBlank()) {
                addView(ui.label("Mark or certificate to look for"))
                addView(ui.body(report.requiredMark, R.color.ink, top = 4))
            }
            if (report.verificationUrl.isNotBlank()) {
                addView(ui.label("Official check"))
                addView(ui.body(report.verificationUrl, R.color.link, top = 4))
            }
            if (report.redFlags.isNotEmpty()) {
                addView(ui.label("Red flags noticed"))
                report.redFlags.forEach { addView(ui.body("•  $it", R.color.danger, top = 4)) }
            }
        })
        content.addView(ui.card().apply {
            addView(ui.title("Conversation"))
            report.transcript.forEach { turn ->
                addView(ui.label(if (turn.isUser) "You" else "Scamurai"))
                addView(ui.body(turn.text, R.color.ink, top = 4))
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
            setBackgroundColor(ui.color(R.color.canvas))
            addView(content)
        }
        dialog.setContentView(scroll, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dialog.window?.setBackgroundDrawable(ColorDrawable(ui.color(R.color.canvas)))
        dialog.show()
    }

    /** Rounded "Save" pill for the chat header. */
    fun saveChipBackground(ui: Ui): GradientDrawable = GradientDrawable().apply {
        setColor(ui.color(R.color.brand))
        cornerRadius = ui.dp(14).toFloat()
    }
}
