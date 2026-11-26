package com.scamurai.app.feature.home

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.scamurai.app.R
import com.scamurai.app.core.ui.SceneArt
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.offline.data.OfflineShieldRepository
import com.scamurai.app.feature.profile.data.AuthRepository
import com.scamurai.app.feature.trip.data.SavedTrip
import com.scamurai.app.feature.trip.data.TripOfflinePack
import com.scamurai.app.feature.trip.data.TripStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Home (design v2): trip picture card, four quick actions, one scam alert, destinations carousel. */
class HomeView(
    private val activity: Activity,
    private val openCheck: () -> Unit,
    private val openTrip: () -> Unit,
    private val openOffline: () -> Unit,
    private val openSos: () -> Unit,
    private val openProfile: () -> Unit,
    private val planDestination: (String) -> Unit = { openTrip() },
) : FrameLayout(activity) {
    private val ui = Ui(activity)
    private val root = ui.column().apply { setPadding(0, ui.dp(20), 0, ui.dp(28)) }

    init {
        addView(ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setBackgroundColor(ui.color(R.color.canvas))
            addView(root)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        render()
    }

    fun onTabShown() = render()

    private fun padded(view: View, top: Int): View = view.apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = ui.dp(top); marginStart = ui.dp(20); marginEnd = ui.dp(20)
        }
    }

    private fun render() {
        root.removeAllViews()
        val auth = AuthRepository(activity)
        val account = if (auth.isSignedIn) auth.account else null
        val trip = TripStore(activity).load()

        root.addView(padded(topBar(account?.displayName), 0))
        root.addView(padded(ui.text(if (account != null) "Namaste, ${account.displayName.substringBefore(' ')}" else "Namaste", 14f, R.color.ink_muted), 22))
        root.addView(padded(ui.text(if (trip != null) "Your ${trip.plan.destination} trip is ready." else "Where to next?", 28f, R.color.ink).apply {
            typeface = ui.serif
            setLineSpacing(0f, 1.1f)
        }, 4))

        root.addView(padded(if (trip != null) tripCard(trip) else planCard(), 16))

        root.addView(padded(ui.grid(4, listOf(
            ui.quickAction(R.drawable.ic2_scan, R.color.brand, R.color.brand_tint, "Scan", openCheck),
            ui.quickAction(R.drawable.ic2_pin, R.color.link, R.color.surface_sunken, "Plan", openTrip),
            ui.quickAction(R.drawable.ic2_chat, R.color.plum, R.color.surface_sunken, "Phrases", openOffline),
            ui.quickAction(R.drawable.ic2_phone, R.color.danger, R.color.danger_tint, "Help", openSos),
        ), gapDp = 8, topDp = 0), 22))

        scamAlert(trip)?.let { root.addView(padded(it, 22)) }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text("Explore India", 20f, R.color.ink).apply { typeface = ui.serif; layoutParams = ui.weighted() })
            addView(ui.textButton("See all").apply { setOnClickListener { openTrip() } })
        }
        root.addView(padded(header, 22))
        root.addView(carousel(trip?.plan?.destination))
    }

    private fun topBar(name: String?): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(activity).apply {
            setImageResource(R.drawable.scamurai_emblem)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = ui.rounded(R.color.ic_launcher_background, 11)
            clipToOutline = true
            contentDescription = "Scamurai logo"
            layoutParams = LinearLayout.LayoutParams(ui.dp(36), ui.dp(36))
        })
        addView(ui.text("Scamurai", 20f, R.color.ink).apply { typeface = ui.serif; layoutParams = ui.weighted(start = 10) })
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(R.color.danger_tint, 17)
            setPadding(ui.dp(12), 0, ui.dp(12), 0)
            addView(View(activity).apply {
                background = ui.rounded(R.color.danger, 4)
                layoutParams = LinearLayout.LayoutParams(ui.dp(7), ui.dp(7)).apply { marginEnd = ui.dp(6) }
            })
            addView(ui.text("SOS", 13f, R.color.danger, Typeface.BOLD))
            contentDescription = "SOS, get help"
            ui.pressable(this, 17)
            setOnClickListener { openSos() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(34)).apply { marginEnd = ui.dp(8) }
        })
        val avatar = if (name != null) {
            ui.text(name.trim().firstOrNull()?.uppercase() ?: "•", 14f, R.color.on_brand, Typeface.BOLD).apply {
                gravity = Gravity.CENTER
                background = ui.rounded(R.color.ink, 18)
                layoutParams = LinearLayout.LayoutParams(ui.dp(36), ui.dp(36))
            }
        } else {
            ui.icon(R.drawable.ic2_user, R.color.ink, 36).apply {
                setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
                background = ui.rounded(R.color.surface, 18, R.color.hairline)
            }
        }
        avatar.contentDescription = if (name != null) "Profile" else "Sign in"
        avatar.isClickable = true
        avatar.setOnClickListener { openProfile() }
        addView(avatar)
    }

    private fun daysUntil(start: String?): Long? = start?.let {
        runCatching {
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(it) ?: return null
            val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            TimeUnit.MILLISECONDS.toDays(date.time - today.timeInMillis)
        }.getOrNull()
    }

    private fun tripCard(trip: SavedTrip): View = ui.column().apply {
        val plan = trip.plan
        background = ui.rounded(R.color.surface, 24, R.color.hairline)
        ui.clip(this, 24)
        ui.pressable(this, 24)
        contentDescription = "Your trip to ${plan.destination}"
        setOnClickListener { openTrip() }

        val picture = FrameLayout(activity).apply {
            addView(ui.scene(SceneArt.forDestination(plan.destination), 196), LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(196)))
            val days = daysUntil(plan.startDate)
            val badge = when {
                days == null -> null
                days > 1 -> "In $days days"
                days == 1L -> "Tomorrow"
                days == 0L -> "Today"
                days > -plan.days -> "Day ${-days + 1} of ${plan.days}"
                else -> null
            }
            if (badge != null) addView(ui.text(badge, 12f, R.color.ink, Typeface.BOLD).apply {
                background = ui.rounded(R.color.surface, 10)
                setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = ui.dp(14); topMargin = ui.dp(14) })
        }
        addView(picture)

        addView(ui.column().apply {
            setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(18))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                addView(ui.text(plan.destination, 24f, R.color.ink).apply { typeface = ui.serif; layoutParams = ui.weighted() })
                addView(ui.text("${plan.days} days · ${plan.travellers} ${if (plan.travellers == 1) "person" else "people"}", 13f, R.color.ink_muted))
            })
            val region = TripOfflinePack(activity).matchRegion(plan.destination)
            val mapReady = region != null && OfflineShieldRepository(activity).isMapDownloaded(region.id)
            val langReady = TripStore(activity).packStatus?.contains("works offline") == true
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = ui.params(top = 12)
                if (mapReady) addView(ui.pill("Offline map", R.color.success, withCheck = true).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = ui.dp(6) })
                if (langReady) addView(ui.pill("Language", R.color.success, withCheck = true).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = ui.dp(6) })
                addView(if (plan.overBudget) ui.pill("Over budget", R.color.caution) else ui.pill("Budget fits", R.color.success, withCheck = true))
            })
        })
    }

    private fun planCard(): View = ui.column().apply {
        background = ui.rounded(R.color.surface, 24, R.color.hairline)
        ui.clip(this, 24)
        addView(ui.scene(R.drawable.scene_jaipur, 176))
        addView(ui.column().apply {
            setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(18))
            addView(ui.text("Plan a trip that fits your budget", 20f, R.color.ink).apply { typeface = ui.serif })
            addView(ui.text("Pick a place, set a budget, get a day-by-day plan.", 14f, R.color.ink_muted).apply { layoutParams = ui.params(top = 6) })
            addView(ui.button("Start planning", primary = true).apply { setOnClickListener { openTrip() } })
        })
    }

    private fun scamAlert(trip: SavedTrip?): View? {
        val region = trip?.let { TripOfflinePack(activity).matchRegion(it.plan.destination) }
            ?: runCatching { OfflineShieldRepository(activity).getStoredRegion() }.getOrNull()
        val advisory = region?.scamAdvisories?.firstOrNull() ?: return null
        val title = advisory.substringBefore(':').trim()
        val body = advisory.substringAfter(':', "").trim().ifBlank { advisory }
        val place = trip?.plan?.destination ?: region.regionTitle.substringBefore(" &").substringBefore(",")
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(R.color.surface, 20, R.color.hairline)
            setPadding(ui.dp(12), ui.dp(12), ui.dp(14), ui.dp(12))
            ui.pressable(this, 20)
            setOnClickListener { openOffline() }
            val art = SceneArt.forProduct(advisory) ?: SceneArt.forDestination(place)
            addView(ui.scene(art, 76, radius = 16).apply { layoutParams = LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)) })
            addView(ui.column().apply {
                layoutParams = ui.weighted(start = 14)
                addView(ui.pill("Scam alert · $place", R.color.caution))
                addView(ui.text(title, 15f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.params(top = 6) })
                addView(ui.text(body, 13f, R.color.ink_muted).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; layoutParams = ui.params(top = 3) })
            })
            addView(ui.icon(R.drawable.ic2_chevron_right, R.color.ink_muted, 18))
        }
    }

    private fun carousel(current: String?): View = HorizontalScrollView(activity).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(ui.dp(20), 0, ui.dp(8), 0)
        layoutParams = ui.params(top = 12)
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            SceneArt.destinations.filterNot { current?.contains(it.name, ignoreCase = true) == true }.forEach { d ->
                addView(ui.column().apply {
                    background = ui.rounded(R.color.surface, 18, R.color.hairline)
                    ui.clip(this, 18)
                    ui.pressable(this, 18)
                    contentDescription = "Plan a trip to ${d.name}"
                    setOnClickListener { planDestination(d.name) }
                    addView(ui.scene(d.scene, 104))
                    addView(ui.column().apply {
                        setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12))
                        addView(ui.text(d.name, 16f, R.color.ink).apply { typeface = ui.serif })
                        addView(ui.text(d.area, 12f, R.color.ink_muted).apply { layoutParams = ui.params(top = 2) })
                    })
                }, LinearLayout.LayoutParams(ui.dp(150), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = ui.dp(12) })
            }
        })
    }
}
