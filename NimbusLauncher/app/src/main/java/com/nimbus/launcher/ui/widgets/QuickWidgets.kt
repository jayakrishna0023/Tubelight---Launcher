package com.nimbus.launcher.ui.widgets

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.PayApps
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.toast
import kotlin.math.abs
import kotlin.math.min

/**
 * Pay: Scan & Pay in one tap (the payment app's own QR scanner), its next quick action
 * (Pay phone number, Bank transfer...) and your UPI and bank apps.
 * Mini 2x1, Slim 4x1, Small 2x2, Medium 4x2.
 */
@SuppressLint("ViewConstructor")
class PayWidget(L: Launcher) : WidgetView(L) {
    private var apps: List<AppInfo> = emptyList()
    private var actions: List<PayApps.Action> = emptyList()
    private var loading = false
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private val scanRect = RectF()
    private val secondRect = RectF()
    private var second: PayApps.Action? = null
    private val appRects = ArrayList<Pair<RectF, AppInfo>>()

    override fun refresh() {
        apps = PayApps.apps(L)
        if (!loading) {
            loading = true
            Exec.bg.execute {
                val a = try { PayApps.actions(L) } catch (e: Exception) { emptyList() }
                Exec.main.post { actions = a; loading = false; invalidate() }
            }
        }
        invalidate()
    }

    private val mini get() = isSlim && width < 250.dp

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        appRects.clear(); secondRect.setEmpty()
        val pad = if (isSlim) 9f.dp else 14f.dp
        val pillH = min(46f.dp, h * .37f)
        val pref = apps.firstOrNull()?.pkg
        second = actions.firstOrNull { it.glyph != Glyph.QR && it.app.pkg == pref }
        when {
            mini -> { scanRect.set(pad, pad, w - pad, h - pad); pill(c, scanRect, true, "Scan & Pay", Glyph.QR) }
            isSlim -> {
                scanRect.set(pad, pad, w * 0.52f, h - pad); pill(c, scanRect, true, "Scan & Pay", Glyph.QR)
                icons(c, apps.take(3), w * 0.52f + 4f.dp, 0f, w - pad / 2, h, labels = false)
            }
            isSmall -> {
                scanRect.set(pad, pad, w - pad, pad + pillH); pill(c, scanRect, true, "Scan & Pay", Glyph.QR)
                icons(c, apps.take(2), pad / 2, pad + pillH, w - pad / 2, h - pad / 3, labels = true)
            }
            else -> {
                val split = second != null
                scanRect.set(pad, pad, if (split) w / 2 - 5f.dp else w - pad, pad + pillH)
                pill(c, scanRect, true, "Scan & Pay", Glyph.QR)
                second?.let { secondRect.set(w / 2 + 5f.dp, pad, w - pad, pad + pillH); pill(c, secondRect, false, it.label, it.glyph) }
                icons(c, apps.take(4), pad / 2, pad + pillH, w - pad / 2, h - pad / 3, labels = true)
            }
        }
    }

    private fun pill(c: Canvas, r: RectF, primary: Boolean, label: String, g: Glyph) {
        p.color = if (primary) Palette.green else (ink and 0x00FFFFFF) or 0x1F000000
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, p)
        val fg = if (primary) Color.WHITE else ink
        val gs = minOf(r.height() * .44f, r.width() * .23f, 20f.dp)
        val gap = min(6f.dp, r.width() * .05f)
        val room = r.width() - gs - gap - min(16f.dp, r.width() * .14f)
        tp.typeface = face(Fonts.semibold)
        tp.textSize = min(14f.sp, r.height() * .42f)
        if (primary && tp.measureText(label) > room) {
            tp.textSize = min(tp.textSize, maxOf(11f.dp, tp.textSize * (room - 1f) / tp.measureText(label)))
        }
        val caption = if (primary && tp.measureText(label) > room) "Scan" else label
        val tw = min(tp.measureText(caption), room)
        if (tw <= 0 || (primary && tp.measureText(caption) > room)) {
            glyph(c, g, r.centerX(), r.centerY(), gs, fg, 2.2f)
            return
        }
        val x0 = r.centerX() - (gs + gap + tw) / 2
        glyph(c, g, x0 + gs / 2, r.centerY(), gs, fg, 2.2f)
        text(c, caption, x0 + gs + gap, r.centerY() - (tp.ascent() + tp.descent()) / 2,
            tp.textSize, fg, Fonts.semibold, maxW = room)
    }

    private fun icons(c: Canvas, list: List<AppInfo>, l: Float, t: Float, r: Float, b: Float, labels: Boolean) {
        if (list.isEmpty()) {
            text(c, "No UPI apps yet", (l + r) / 2, (t + b) / 2 + 5f.dp, min(13f.sp, (r - l) * .124f), text2, Fonts.medium, Paint.Align.CENTER, r - l)
            return
        }
        val n = list.size
        val cw = (r - l) / n
        val s = min(min(cw * 0.56f, (b - t) * (if (labels) 0.5f else 0.62f)), 44f.dp)
        val cy = if (labels) t + (b - t) * 0.42f else (t + b) / 2
        list.forEachIndexed { i, a ->
            val cx = l + cw * i + cw / 2
            L.model.icon(a.key)?.let { bmp -> dst.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2); c.drawBitmap(bmp, null, dst, bp) }
            if (labels) text(c, a.label, cx, cy + s / 2 + 14f.dp, 10.5f.sp, text2, Fonts.medium, Paint.Align.CENTER, cw - 4f.dp)
            appRects += RectF(l + cw * i, t, l + cw * (i + 1), b) to a
        }
    }

    override fun onTap(x: Float, y: Float) {
        if (scanRect.contains(x, y)) { PayApps.scanAndPay(L); return }
        second?.let { if (secondRect.contains(x, y)) { PayApps.run(L, it); return } }
        appRects.firstOrNull { it.first.contains(x, y) }?.let { L.launchApp(it.second, null); return }
        apps.firstOrNull()?.let { L.launchApp(it, null) }
    }
}

/**
 * Small Google search bar (Mini 2x1 or Slim 4x1): tap to search, the mic for voice search and
 * the camera for Google Lens. Falls back to Tubelight Search when the Google app is missing.
 */
@SuppressLint("ViewConstructor")
class SearchWidget(L: Launcher) : WidgetView(L) {
    companion object { const val GOOGLE = "com.google.android.googlequicksearchbox" }
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private var micX = -1f
    private var lensX = -1f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        radius = h / 2f
    }

    private fun googleIcon() = L.model.apps.firstOrNull { it.pkg == GOOGLE && !it.isWork }?.let { L.model.icon(it.key) }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val cy = h / 2
        val wide = w > 250f.dp
        val pad = if (wide) 14f.dp else 10f.dp
        val s = min(h * 0.5f, if (wide) 26f.dp else 22f.dp)
        val icon = googleIcon()
        if (icon != null) { dst.set(pad, cy - s / 2, pad + s, cy + s / 2); c.drawBitmap(icon, null, dst, bp) }
        else glyph(c, Glyph.SEARCH, pad + s / 2, cy, s * 0.8f, ink, 2.4f)
        val gx = w - pad - 11f.dp
        if (wide) {
            lensX = gx; micX = gx - 40f.dp
            glyph(c, Glyph.CAMERA, lensX, cy, 22f.dp, ink, 2f)
        } else { micX = gx; lensX = -1f }
        glyph(c, Glyph.MIC, micX, cy, 22f.dp, ink, 2f)
        val tx = pad + s + (if (wide) 10f.dp else 8f.dp)
        text(c, if (wide) "Search Google" else "Search", tx, cy + 5f.sp, if (wide) 15f.sp else 14f.sp, text2, Fonts.medium, maxW = micX - (if (wide) 20f.dp else 13f.dp) - tx)
    }

    override fun onTap(x: Float, y: Float) {
        when {
            lensX > 0 && abs(x - lensX) < 22f.dp -> lens()
            micX > 0 && abs(x - micX) < 22f.dp -> voice()
            else -> search()
        }
    }

    private fun search() {
        if (L.safeStart(Intent("android.search.action.GLOBAL_SEARCH").setPackage(GOOGLE))) return
        val i = L.packageManager.getLaunchIntentForPackage(GOOGLE)
        if (i != null && L.safeStart(i)) return
        L.openSpotlight()
    }

    private fun voice() {
        if (L.safeStart(Intent("android.speech.action.WEB_SEARCH").setPackage(GOOGLE))) return
        if (L.safeStart(Intent(Intent.ACTION_VOICE_COMMAND))) return
        L.toast("Voice search isn't available")
    }

    private fun lens() {
        if (L.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("googleapp://lens")).setPackage(GOOGLE))) return
        val i = L.packageManager.getLaunchIntentForPackage("com.google.ar.lens")
        if (i != null && L.safeStart(i)) return
        L.toast("Google Lens isn't available")
    }
}

/**
 * Food: your delivery and quick-grocery apps, most used first, under a meal-time greeting
 * ("Lunch", "Dinner"...). The Smart Stack shows it by itself at lunch and dinner time.
 * Slim 4x1, Small 2x2, Medium 4x2.
 */
@SuppressLint("ViewConstructor")
class FoodWidget(L: Launcher) : WidgetView(L) {
    private var apps: List<com.nimbus.launcher.model.AppInfo> = emptyList()
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private val rects = ArrayList<Pair<RectF, com.nimbus.launcher.model.AppInfo>>()

    override fun refresh() { apps = com.nimbus.launcher.model.FoodApps.apps(L); invalidate() }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        rects.clear()
        val FA = com.nimbus.launcher.model.FoodApps
        val orange = Palette.orange
        if (isSlim) {
            val pad = 10f.dp
            p.color = (orange and 0x00FFFFFF) or 0x33000000
            c.drawCircle(pad + 18f.dp, h / 2, 18f.dp, p)
            glyph(c, Glyph.FORK, pad + 18f.dp, h / 2, 20f.dp, orange, 2.2f)
            grid(c, apps.take(4), pad + 44f.dp, 0f, w - pad, h, 1, 4, labels = false)
            return
        }
        val pad = 15f.dp
        glyph(c, Glyph.FORK, pad + 9f.dp, pad + 10f.dp, 18f.dp, orange, 2.2f)
        text(c, FA.meal(), pad + 26f.dp, pad + 15f.dp, 15f.sp, ink, Fonts.bold, maxW = w - 2 * pad - 26f.dp)
        if (!isSmall) text(c, "Order from your favourites", w - pad, pad + 15f.dp, 12f.sp, text2, Fonts.medium, Paint.Align.RIGHT, w * 0.45f)
        val top = pad + 30f.dp
        if (apps.isEmpty()) {
            text(c, "No food apps yet", w / 2, (top + h) / 2 + 5f.sp, 13f.sp, text2, Fonts.medium, Paint.Align.CENTER)
            return
        }
        if (isSmall) grid(c, apps.take(4), pad / 2, top, w - pad / 2, h - pad / 2, 2, 2, labels = false)
        else grid(c, apps.take(4), pad / 2, top, w - pad / 2, h - pad / 3, 1, 4, labels = true)
    }

    private fun grid(c: Canvas, list: List<com.nimbus.launcher.model.AppInfo>, l: Float, t: Float, r: Float, b: Float, rows: Int, cols: Int, labels: Boolean) {
        val cw = (r - l) / cols; val ch = (b - t) / rows
        val s = min(min(cw * 0.58f, ch * (if (labels) 0.56f else 0.7f)), 46f.dp)
        list.take(rows * cols).forEachIndexed { i, a ->
            val cx = l + cw * (i % cols) + cw / 2
            val cy = t + ch * (i / cols) + (if (labels) ch * 0.4f else ch / 2)
            L.model.icon(a.key)?.let { bmp -> dst.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2); c.drawBitmap(bmp, null, dst, bp) }
            if (labels) text(c, a.label, cx, cy + s / 2 + 14f.dp, 10.5f.sp, text2, Fonts.medium, Paint.Align.CENTER, cw - 4f.dp)
            rects += RectF(l + cw * (i % cols), t + ch * (i / cols), l + cw * (i % cols + 1), t + ch * (i / cols + 1)) to a
        }
    }

    override fun onTap(x: Float, y: Float) {
        rects.firstOrNull { it.first.contains(x, y) }?.let { L.launchApp(it.second, null); return }
        apps.firstOrNull()?.let { L.launchApp(it, null) }
    }
}
