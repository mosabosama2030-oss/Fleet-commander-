package com.mosaabai.fleetcommander.notifications

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.mosaabai.fleetcommander.shift.OfferVerdictCard
import com.mosaabai.fleetcommander.shift.VerdictAccent

/**
 * The one thing the driver reads while an offer is counting down.
 *
 * A small, non-touchable panel pinned near the top of the screen: the verdict
 * word, the two numbers it came from, and why. It never takes a tap, never
 * covers the accept button, and disappears on its own.
 */
class OfferVerdictOverlay(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var hideTask: Runnable? = null

    fun canDraw(): Boolean = Settings.canDrawOverlays(context)

    fun show(card: OfferVerdictCard) {
        if (!canDraw()) return
        hide()
        val panel = buildPanel(card)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = TOP_MARGIN_PX
        }

        runCatching { windowManager.addView(panel, params) }
            .onSuccess { view = panel }
            .onFailure { view = null }

        val task = Runnable { hide() }
        hideTask = task
        handler.postDelayed(task, card.ttlSeconds * 1_000L)
    }

    fun hide() {
        hideTask?.let(handler::removeCallbacks)
        hideTask = null
        view?.let { panel -> runCatching { windowManager.removeView(panel) } }
        view = null
    }

    private fun buildPanel(card: OfferVerdictCard): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(28, 18, 28, 18)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = GradientDrawable().apply {
            cornerRadius = 26f
            setColor(backgroundOf(card.accent))
            setStroke(3, strokeOf(card.accent))
        }
        addView(label(card.headlineArabic, 34f, Color.WHITE, true))
        addView(label(card.numbersArabic, 15f, Color.WHITE, false))
        addView(label(card.reasonArabic, 12f, Color.parseColor("#EAF4F7"), false))
    }

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxWidth = 620
        }

    private fun backgroundOf(accent: VerdictAccent): Int = when (accent) {
        VerdictAccent.GREEN -> Color.parseColor("#E0145C36")
        VerdictAccent.AMBER -> Color.parseColor("#E08A5A00")
        VerdictAccent.RED -> Color.parseColor("#E09C1C1C")
        VerdictAccent.GREY -> Color.parseColor("#E0333A3F")
    }

    private fun strokeOf(accent: VerdictAccent): Int = when (accent) {
        VerdictAccent.GREEN -> Color.parseColor("#42E6D0")
        VerdictAccent.AMBER -> Color.parseColor("#FFD38A")
        VerdictAccent.RED -> Color.parseColor("#FF8A8A")
        VerdictAccent.GREY -> Color.parseColor("#9CB0BC")
    }

    private companion object {
        const val TOP_MARGIN_PX = 160
    }
}
