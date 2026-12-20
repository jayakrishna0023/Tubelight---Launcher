package com.nimbus.launcher.ui.overlay

import android.annotation.SuppressLint
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.ui.DrawableView
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassFrame
import com.nimbus.launcher.ui.widgets.WidgetRegistry
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.GlyphDrawable
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp

/** Widget gallery sheet: live previews of Tubelight widgets plus every Android widget installed. */
@SuppressLint("ViewConstructor")
class WidgetPickerOverlay(L: Launcher) : Overlay(L) {
    private val sheet = GlassFrame(L, Glass.Kind.PANEL, 30f.dp)
    private val sheetH = (L.profile.height * 0.84f).toInt()

    init {
        setBackgroundColor(0x33000000)
        setOnClickListener { dismiss() }
        sheet.isClickable = true
        val col = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 10.dp, 0, L.insetBottom + 24.dp) }
        col.addView(View(L).apply {
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 3f.dp; setColor(0x66FFFFFF) }
        }, LinearLayout.LayoutParams(38.dp, 5.dp).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = 8.dp })

        val head = FrameLayout(L)
        head.addView(TextView(L).apply { text = "Add Widget"; setTextColor(Glass.contentColor); textSize = 22f; typeface = Fonts.bold },
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_VERTICAL or Gravity.START).apply { leftMargin = 20.dp })
        head.addView(DrawableView(L, GlyphDrawable(Glyph.CLOSE, Glass.contentColor, 2.4f)).apply { setOnClickListener { dismiss() } },
            FrameLayout.LayoutParams(30.dp, 30.dp, Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = 18.dp })
        col.addView(head, LinearLayout.LayoutParams(MATCH, 44.dp))

        col.addView(section("Tubelight Widgets"))
        val strips = HashMap<Int, LinearLayout>()
        val unit = 128.dp
        val builtins = listOf(
            // New in 3.1
            Triple("minimal_clock", 4, 2), Triple("minimal_search", 4, 1),
            Triple(Widgets.MONEY, 2, 2), Triple(Widgets.VINYL, 2, 2), Triple(Widgets.PINNED, 2, 2), Triple(Widgets.ACTIONS, 2, 2), Triple(Widgets.AGENDA, 2, 2), Triple(Widgets.TIMER, 2, 2),
            Triple(Widgets.PHOTO, 2, 2), Triple(Widgets.STORAGE, 2, 2), Triple(Widgets.DATECARD, 2, 2), Triple(Widgets.DICE, 2, 2), Triple(Widgets.PAIRS, 2, 2),
            Triple(Widgets.MONEY, 4, 2), Triple(Widgets.VINYL, 4, 2), Triple(Widgets.PINNED, 4, 2), Triple(Widgets.ACTIONS, 4, 1), Triple(Widgets.AGENDA, 4, 1), Triple(Widgets.INTENTION, 4, 1), Triple(Widgets.SHELF, 4, 1),
            Triple(Widgets.TIMER, 4, 1), Triple(Widgets.STORAGE, 4, 2), Triple(Widgets.PHOTO, 4, 2), Triple(Widgets.MONEY, 4, 1),
            // New in 3.0
            Triple(Widgets.STYLECLOCK, 2, 2), Triple(Widgets.STOPWATCH, 2, 2), Triple(Widgets.WORLDCLOCK, 2, 2), Triple(Widgets.COUNTDOWN, 2, 2), Triple(Widgets.GAME, 2, 2), Triple(Widgets.CHECKLIST, 2, 2),
            Triple(Widgets.STYLECLOCK, 4, 2), Triple(Widgets.STOPWATCH, 4, 2), Triple(Widgets.WORLDCLOCK, 4, 2), Triple(Widgets.COUNTDOWN, 4, 2), Triple(Widgets.GAME, 4, 2), Triple(Widgets.CHECKLIST, 4, 2),
            Triple(Widgets.STYLECLOCK, 4, 1), Triple(Widgets.STOPWATCH, 4, 1), Triple(Widgets.WORLDCLOCK, 4, 1), Triple(Widgets.COUNTDOWN, 4, 1),
            Triple(Widgets.SPACER, 4, 1), Triple(Widgets.PAY, 2, 2), Triple(Widgets.FOOD, 2, 2),
            Triple(Widgets.FOOD, 4, 1), Triple(Widgets.FOOD, 4, 2), Triple(Widgets.GLANCE, 4, 1), Triple(Widgets.GLANCE, 4, 2),
            Triple(Widgets.NOTIFS, 2, 2), Triple(Widgets.NOTIFS, 4, 2), Triple(Widgets.MAIL, 4, 2),
            Triple(Widgets.SEARCH, 4, 1), Triple(Widgets.SEARCH, 2, 1), Triple(Widgets.PAY, 4, 1), Triple(Widgets.PAY, 2, 1),
            Triple(Widgets.PAY, 4, 2),
            Triple(Widgets.SMARTSTACK, 2, 2), Triple(Widgets.TOGGLES, 2, 2), Triple(Widgets.MODES, 2, 2),
            Triple(Widgets.SMARTSTACK, 4, 2), Triple(Widgets.TOGGLES, 4, 2), Triple(Widgets.MODES, 4, 2),
            Triple(Widgets.MUSIC, 2, 1), Triple(Widgets.MUSIC, 4, 1), Triple(Widgets.SHORTCUTS, 4, 1), Triple(Widgets.TOGGLES, 4, 1), Triple(Widgets.SUGGESTIONS, 4, 1),
            Triple(Widgets.WEATHER, 2, 2), Triple(Widgets.SCREENTIME, 2, 2), Triple(Widgets.SHORTCUTS, 2, 2), Triple(Widgets.MUSIC, 2, 2), Triple(Widgets.CLOCK, 2, 2), Triple(Widgets.CALENDAR, 2, 2), Triple(Widgets.BATTERY, 2, 2), Triple(Widgets.SYSTEM, 2, 2),
            Triple(Widgets.NOTES, 2, 2), Triple(Widgets.DOTCLOCK, 4, 2), Triple(Widgets.SHORTCUTS, 4, 2), Triple(Widgets.SCREENTIME, 4, 2), Triple(Widgets.WEATHER, 4, 2), Triple(Widgets.MUSIC, 4, 2), Triple(Widgets.TIME, 4, 2), Triple(Widgets.CALENDAR, 4, 2), Triple(Widgets.BATTERY, 4, 2),
            Triple(Widgets.SYSTEM, 4, 2), Triple(Widgets.SUGGESTIONS, 4, 2), Triple(Widgets.NOTES, 4, 2), Triple(Widgets.SUGGESTIONS, 4, 4)
        )
        for ((kind, sx, sy) in builtins) {
            val w = if (sx >= 4) unit * 2 + 12.dp else unit
            val h = when { sy >= 4 -> unit * 2; sy == 1 -> (unit * 0.62f).toInt(); else -> unit }
            val cell = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(6.dp, 0, 6.dp, 0) }
            val frame = object : FrameLayout(L) {
                override fun onInterceptTouchEvent(ev: MotionEvent) = true
            }
            frame.setOnClickListener { this@WidgetPickerOverlay.L.addBuiltinWidget(kind, sx, sy); dismiss() }
            WidgetRegistry.create(L, kind)?.let { frame.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
            cell.addView(frame, LinearLayout.LayoutParams(w, h))
            val size = Widgets.sizeName(sx, sy)
            cell.addView(TextView(L).apply {
                text = "${Widgets.title(kind)} · $size"; setTextColor(Glass.contentColor2); textSize = 12f; gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(w, WRAP).apply { topMargin = 6.dp })
            val sizeKey = if (sy >= 4) 2 else if (sy == 1) 3 else if (sx >= 4) 1 else 0
            val strip = strips.getOrPut(sizeKey) {
                LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL; setPadding(14.dp, 0, 14.dp, 0) }.also { s ->
                    col.addView(HorizontalScrollView(L).apply { isHorizontalScrollBarEnabled = false; addView(s) },
                        LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 14.dp })
                }
            }
            strip.addView(cell)
        }

        col.addView(section("Android Widgets"))
        val list = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL; setPadding(16.dp, 0, 16.dp, 0) }
        col.addView(list)
        Exec.bg.execute {
            val providers = try { L.widgetManager.installedProviders } catch (e: Exception) { emptyList<AppWidgetProviderInfo>() }
            val pm = L.packageManager
            val sorted = providers.map { info ->
                val app = try { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() } catch (e: Exception) { info.provider.packageName }
                Triple(info, app, info.loadLabel(pm))
            }.sortedWith(compareBy({ it.second.lowercase() }, { it.third.lowercase() }))
            Exec.main.post {
                if (sorted.isEmpty()) list.addView(TextView(L).apply { text = "No widgets installed"; setTextColor(Glass.contentColor2); setPadding(6.dp, 6.dp, 0, 0) })
                var lastApp = ""
                for ((info, app, label) in sorted) {
                    if (app != lastApp) {
                        lastApp = app
                        list.addView(TextView(L).apply { text = app; setTextColor(Glass.contentColor); textSize = 15f; typeface = Fonts.semibold; setPadding(4.dp, 14.dp, 0, 6.dp) })
                    }
                    list.addView(providerRow(L, info, label), LinearLayout.LayoutParams(MATCH, 64.dp).apply { bottomMargin = 8.dp })
                }
            }
        }

        val scroll = ScrollView(L).apply { isVerticalScrollBarEnabled = false; addView(col) }
        sheet.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(sheet, LayoutParams(MATCH, sheetH, Gravity.BOTTOM).apply { leftMargin = 6.dp; rightMargin = 6.dp })
    }

    private fun section(t: String) = TextView(context).apply {
        text = t; setTextColor(Glass.contentColor); textSize = 17f; typeface = Fonts.bold
        setPadding(20.dp, 16.dp, 20.dp, 10.dp)
    }

    private fun providerRow(ctx: Context, info: AppWidgetProviderInfo, label: String): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 16f.dp; setColor(if (Palette.dark) 0x33FFFFFF else 0x40FFFFFF) }
            setPadding(10.dp, 0, 14.dp, 0)
            setOnClickListener { L.startAddAndroidWidget(info); dismiss() }
        }
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        row.addView(img, LinearLayout.LayoutParams(64.dp, 48.dp))
        Exec.io.execute {
            val d: Drawable? = try { info.loadPreviewImage(ctx, 0) ?: info.loadIcon(ctx, 0) } catch (e: Exception) { null }
            img.post { img.setImageDrawable(d) }
        }
        val (sx, sy) = L.spansFor(info)
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(12.dp, 0, 0, 0) }
        texts.addView(TextView(ctx).apply { text = label; setTextColor(Glass.contentColor); textSize = 15f; typeface = Fonts.medium; isSingleLine = true })
        texts.addView(TextView(ctx).apply { text = "$sx × $sy"; setTextColor(Glass.contentColor2); textSize = 12.5f })
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(DrawableView(ctx, GlyphDrawable(Glyph.PLUS, Palette.accent, 2.6f)), LinearLayout.LayoutParams(22.dp, 22.dp))
        return row
    }

    override fun animateIn() {
        alpha = 0f
        animate().alpha(1f).setDuration(Anim.d(180)).start()
        sheet.translationY = sheetH.toFloat()
        sheet.animate().translationY(0f).setDuration(Anim.d(380)).setInterpolator(Anim.ease).start()
    }

    override fun animateOut(end: () -> Unit) {
        sheet.animate().translationY(sheetH.toFloat()).setDuration(Anim.d(260)).setInterpolator(Anim.accel).start()
        animate().alpha(0f).setDuration(Anim.d(270)).withEndAction(end).start()
    }
}
