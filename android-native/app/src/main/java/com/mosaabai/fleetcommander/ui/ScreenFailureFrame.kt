package com.mosaabai.fleetcommander.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import com.mosaabai.fleetcommander.safety.CrashScreenTracker
import com.mosaabai.fleetcommander.safety.FleetCrashGuardian
import com.mosaabai.fleetcommander.safety.ScreenFailureTexts

/**
 * Holds the app's Compose content and never lets it fail into an empty page.
 *
 * Compose cannot catch a failure in its own composition from inside a composable
 * (the compiler rejects try/catch around composable calls), but the first
 * composition of a `ComposeView` happens while it is attached and measured.
 * Catching attach, measure, layout and draw here therefore covers the moment the
 * app builds a screen, which is when a blank screen would otherwise appear.
 *
 * On failure: the reason goes to the crash log with the screen name the captain
 * was on, and the content is replaced by a short Arabic panel with the
 * exception line, "إعادة المحاولة" and "انسخ التقرير".
 *
 * Presentation only: it never changes what a screen does.
 */
class ScreenFailureFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private var contentFactory: (() -> View)? = null
    private var failureShown = false

    init {
        setBackgroundColor(FleetDesignTokens.Canvas.toArgb())
    }

    /** Builds the real content; called once now and again on every retry. */
    fun setContentFactory(factory: () -> View) {
        contentFactory = factory
        failureShown = false
        removeAllViews()
        addView(factory(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        try {
            super.onAttachedToWindow()
        } catch (fatal: VirtualMachineError) {
            throw fatal
        } catch (fatal: ThreadDeath) {
            throw fatal
        } catch (error: Throwable) {
            // A ComposeView builds its first composition while attaching.
            onFailure(error)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        try {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        } catch (fatal: VirtualMachineError) {
            throw fatal
        } catch (fatal: ThreadDeath) {
            throw fatal
        } catch (error: Throwable) {
            onFailure(error)
            setMeasuredDimension(sizeOf(widthMeasureSpec), sizeOf(heightMeasureSpec))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        try {
            super.onLayout(changed, left, top, right, bottom)
        } catch (fatal: VirtualMachineError) {
            throw fatal
        } catch (fatal: ThreadDeath) {
            throw fatal
        } catch (error: Throwable) {
            onFailure(error)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        try {
            super.dispatchDraw(canvas)
        } catch (fatal: VirtualMachineError) {
            throw fatal
        } catch (fatal: ThreadDeath) {
            throw fatal
        } catch (error: Throwable) {
            onFailure(error)
        }
    }

    private fun onFailure(error: Throwable) {
        if (failureShown) return
        failureShown = true
        // Never add or remove views in the middle of a measure/layout pass.
        post { showFailurePanel(error) }
    }

    private fun showFailurePanel(error: Throwable) {
        val screen = CrashScreenTracker.current()
        runCatching { FleetCrashGuardian.storeFor(context).record(screen, error) }
        removeAllViews()
        addView(
            buildFailurePanel(screen, error),
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    private fun retry() {
        val factory = contentFactory ?: return
        failureShown = false
        removeAllViews()
        addView(factory(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        requestLayout()
    }

    private fun buildFailurePanel(screen: String, error: Throwable): View {
        val text = ScreenFailureTexts.forScreen(screen, error)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setGravity(Gravity.CENTER_VERTICAL)
            setPadding(24.dp, 32.dp, 24.dp, 32.dp)
            setBackgroundColor(FleetDesignTokens.Canvas.toArgb())
        }
        column.addView(
            label("⚠", 22f, FleetDesignTokens.Danger.toArgb(), bold = true),
            fullWidth(),
        )
        column.addView(
            label(text.title, 17f, FleetDesignTokens.TextPrimary.toArgb(), bold = true),
            fullWidth(),
        )
        column.addView(
            label(text.body, 13f, FleetDesignTokens.TextSecondary.toArgb()),
            fullWidth(),
        )
        column.addView(
            label(text.technical, 10f, FleetDesignTokens.TextMuted.toArgb()),
            fullWidth(),
        )
        column.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(
                    actionButton(text.retryLabel, filled = true) { retry() },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
                addView(
                    actionButton(text.copyLabel, filled = false) { copyReport() },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { leftMargin = 10.dp },
                )
            },
            fullWidth(),
        )
        return ScrollView(context).apply {
            setFillViewport(true)
            setBackgroundColor(FleetDesignTokens.Canvas.toArgb())
            addView(column)
        }
    }

    private fun label(value: String, sizeSp: Float, colorArgb: Int, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = sizeSp
            setTextColor(colorArgb)
            setGravity(Gravity.START)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun actionButton(value: String, filled: Boolean, onClick: () -> Unit): Button =
        Button(context).apply {
            text = value
            textSize = 13f
            setAllCaps(false)
            setTextColor(
                if (filled) FleetDesignTokens.Canvas.toArgb() else FleetDesignTokens.TextPrimary.toArgb(),
            )
            background = GradientDrawable().apply {
                setShape(GradientDrawable.RECTANGLE)
                setCornerRadius(14.dp.toFloat())
                setColor(
                    if (filled) {
                        FleetDesignTokens.Accent.toArgb()
                    } else {
                        FleetDesignTokens.SurfaceRaised.toArgb()
                    },
                )
                if (!filled) setStroke(1.dp, FleetDesignTokens.BorderStrong.toArgb())
            }
            setOnClickListener { onClick() }
        }

    private fun fullWidth(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = 12.dp }

    private fun copyReport() {
        val report = runCatching {
            FleetCrashGuardian.storeFor(context).buildReport()
        }.getOrNull()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val copied = report != null && clipboard != null && runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText("Fleet Commander — تقرير الأخطاء", report))
            true
        }.getOrDefault(false)
        Toast.makeText(
            context,
            if (copied) ScreenFailureTexts.COPIED_LABEL else ScreenFailureTexts.COPY_FAILED_LABEL,
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun sizeOf(measureSpec: Int): Int = when (MeasureSpec.getMode(measureSpec)) {
        MeasureSpec.UNSPECIFIED -> 0
        else -> MeasureSpec.getSize(measureSpec)
    }

    private val Int.dp: Int
        get() = (this * resources.displayMetrics.density).toInt()
}
