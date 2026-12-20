package com.nimbus.launcher.island

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.media.NowPlaying
import com.nimbus.launcher.util.*
import kotlin.math.abs

/** The compact player the notch opens into. Controls the app that is playing; nothing here is stored. */
@SuppressLint("ViewConstructor")
internal class PlayerCard(context: Context, private val onClose: () -> Unit, onOpenApp: (View) -> Unit, onPlayPause: () -> Unit) : LinearLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var shownArt: Bitmap? = null
    private var position = -1L
    private var duration = 0L

    private val cover = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable().apply { cornerRadius = 12f.dp; setColor(0xFF2C2C2E.toInt()) }
        clipToOutline = true
        setOnClickListener { onOpenApp(this) }
    }
    private val title = line(16f, Color.WHITE, strong = true)
    private val artist = line(13.5f, 0xFFB4B4BA.toInt(), strong = false)
    private val play = button(Glyph.PLAY, "Play") { onPlayPause() }
    private val progress = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            if (duration <= 0) return
            val r = height / 2f
            paint.color = 0x3DFFFFFF
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, paint)
            val done = width * (position.toFloat() / duration).coerceIn(0f, 1f)
            paint.color = Color.WHITE
            if (done > 0f) {
                if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.drawRoundRect(width - done, 0f, width.toFloat(), height.toFloat(), r, r, paint)
                else canvas.drawRoundRect(0f, 0f, done, height.toFloat(), r, r, paint)
            }
        }
    }.apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = 26f.dp
            setColor(0xFF09090B.toInt())
            setStroke(1.dp, NotchPill.EDGE)
        }
        setPadding(16.dp, 16.dp, 16.dp, 8.dp)
        isClickable = true // empty parts of the card don't reach the icons below
        filterTouchesWhenObscured = true
        accessibilityPaneTitle = "Now playing"
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(cover, LayoutParams(54.dp, 54.dp))
        val words = LinearLayout(context).apply { orientation = VERTICAL }
        words.addView(title, LayoutParams(MATCH, WRAP))
        words.addView(artist, LayoutParams(MATCH, WRAP))
        top.addView(words, LayoutParams(0, WRAP, 1f).apply { marginStart = 12.dp })
        addView(top, LayoutParams(MATCH, WRAP))
        addView(progress, LayoutParams(MATCH, 3.dp).apply { topMargin = 14.dp })
        val controls = LinearLayout(context).apply { gravity = Gravity.CENTER }
        controls.addView(button(Glyph.PREV, "Previous") { NowPlaying.previous() }, LayoutParams(52.dp, 48.dp))
        controls.addView(play, LayoutParams(52.dp, 48.dp).apply { marginStart = 22.dp; marginEnd = 22.dp })
        controls.addView(button(Glyph.NEXT, "Next") { NowPlaying.next() }, LayoutParams(52.dp, 48.dp))
        addView(controls, LayoutParams(MATCH, WRAP).apply { topMargin = 4.dp })
    }

    private fun line(size: Float, color: Int, strong: Boolean) = TextView(context).apply {
        textSize = size
        typeface = if (strong) Fonts.semibold else Fonts.regular
        setTextColor(color)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun button(glyph: Glyph, name: String, click: () -> Unit) = ImageView(context).apply {
        setImageDrawable(GlyphDrawable(glyph, Color.WHITE))
        setPadding(14.dp, 12.dp, 14.dp, 12.dp)
        background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, GradientDrawable().apply { cornerRadius = 24f.dp; setColor(Color.WHITE) })
        contentDescription = name
        filterTouchesWhenObscured = true
        setOnClickListener { runCatching(click) }
    }

    fun bind(track: NowPlaying.Track, name: String, by: String) {
        title.text = name
        artist.text = by
        artist.visibility = if (by.isEmpty()) GONE else VISIBLE
        if (shownArt !== track.art || cover.drawable == null) {
            shownArt = track.art
            if (track.art != null) { cover.setPadding(0, 0, 0, 0); cover.setImageBitmap(track.art) }
            else { cover.setPadding(14.dp, 14.dp, 14.dp, 14.dp); cover.setImageDrawable(GlyphDrawable(Glyph.MUSIC, 0xFFB4B4BA.toInt())) }
        }
        cover.contentDescription = "Open the music app"
        play.setImageDrawable(GlyphDrawable(if (track.playing) Glyph.PAUSE else Glyph.PLAY, Color.WHITE))
        play.contentDescription = if (track.playing) "Pause" else "Play"
        time(track)
    }

    fun time(track: NowPlaying.Track) {
        duration = track.duration
        position = track.positionNow()
        progress.invalidate()
    }

    private fun swipedUp(e: MotionEvent) = downY - e.rawY > slop * 1.5f && downY - e.rawY > abs(e.rawX - downX)

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY }
            MotionEvent.ACTION_MOVE -> if (swipedUp(ev)) { onClose(); return true }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_MOVE && swipedUp(event)) onClose()
        return true
    }
}
