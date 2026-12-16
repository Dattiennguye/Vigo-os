package com.vigo.themeinstaller

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.Interpolator

/**
 * Draws the island. All rects are in screen coordinates; [originX]/[originY] is the
 * current window position, so drawing subtracts it.
 */
class IslandView(context: Context) : View(context) {

    enum class Mode { NOTIFICATION, CHARGING }

    var collapsed = RectF()
    var expanded = RectF()
    var originX = 0f
    var originY = 0f
    var holeCx = 0f
    var holeCy = 0f
    var holeR = 0f
    var showIdle = true

    var mode = Mode.NOTIFICATION
    var icon: Drawable? = null
    var appLabel: CharSequence = ""
    var title: CharSequence = ""
    var body: CharSequence = ""
    var chargeLevel = 0

    /** 0 = collapsed pill, 1 = fully expanded. */
    var fraction = 0f
        private set
    private var animator: ValueAnimator? = null

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private fun dp(v: Float) = v * d

    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8E8E93"); textSize = 12 * sp }
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 15 * sp; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C7C7CC"); textSize = 14 * sp }
    private val green = Color.parseColor("#30D158")
    private val chargePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = green; textSize = 14 * sp; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f) }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cur = RectF()
    private val clip = Path()

    fun animateTo(target: Float, duration: Long, interpolator: Interpolator, onEnd: (() -> Unit)? = null) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(fraction, target).apply {
            this.duration = duration
            this.interpolator = interpolator
            addUpdateListener { fraction = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(animation: android.animation.Animator) { if (!cancelled) onEnd?.invoke() }
            })
            start()
        }
    }

    fun snapTo(f: Float) {
        animator?.cancel(); fraction = f; invalidate()
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    override fun onDraw(canvas: Canvas) {
        val f = fraction
        canvas.save()
        canvas.translate(-originX, -originY)

        cur.set(
            lerp(collapsed.left, expanded.left, f), lerp(collapsed.top, expanded.top, f),
            lerp(collapsed.right, expanded.right, f), lerp(collapsed.bottom, expanded.bottom, f)
        )
        val endRadius = if (mode == Mode.NOTIFICATION) dp(30f) else expanded.height() / 2
        val radius = lerp(collapsed.height() / 2, endRadius, f.coerceIn(0f, 1f))
        pill.alpha = if (showIdle) 255 else (f * 4f).coerceIn(0f, 1f).times(255).toInt()
        if (pill.alpha > 0) canvas.drawRoundRect(cur, radius, radius, pill)

        val contentAlpha = ((f - 0.55f) / 0.45f).coerceIn(0f, 1f)
        if (contentAlpha > 0f) {
            clip.reset(); clip.addRoundRect(cur, radius, radius, Path.Direction.CW)
            canvas.clipPath(clip)
            val a = (contentAlpha * 255).toInt()
            if (mode == Mode.NOTIFICATION) drawNotification(canvas, a) else drawCharging(canvas, a)
        }
        canvas.restore()
    }

    private fun drawNotification(c: Canvas, a: Int) {
        val e = expanded
        val pad = dp(14f)
        val iconSize = dp(42f)
        val iconLeft = e.left + pad
        val iconTop = e.top + (e.height() - iconSize) / 2
        icon?.let { dr ->
            c.save()
            val p = Path().apply {
                addRoundRect(RectF(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize), dp(11f), dp(11f), Path.Direction.CW)
            }
            c.clipPath(p)
            dr.setBounds(iconLeft.toInt(), iconTop.toInt(), (iconLeft + iconSize).toInt(), (iconTop + iconSize).toInt())
            dr.alpha = a
            dr.draw(c)
            c.restore()
        }
        val textX = iconLeft + iconSize + dp(12f)
        val right = e.right - pad

        // Row beside the camera: app name on the left, "bây giờ" on the right — both keep clear of the hole.
        val rowBaseline = holeCy + labelPaint.textSize / 3
        labelPaint.alpha = a
        val now = "bây giờ"
        c.drawText(now, right - labelPaint.measureText(now), rowBaseline, labelPaint)
        val labelMax = holeCx - holeR - dp(10f) - textX
        if (labelMax > dp(20f)) {
            val lbl = TextUtils.ellipsize(appLabel, labelPaint, labelMax, TextUtils.TruncateAt.END)
            c.drawText(lbl, 0, lbl.length, textX, rowBaseline, labelPaint)
        }

        val textW = right - textX
        val titleBase = collapsed.bottom + dp(14f)
        titlePaint.alpha = a
        val t = TextUtils.ellipsize(title, titlePaint, textW, TextUtils.TruncateAt.END)
        c.drawText(t, 0, t.length, textX, titleBase, titlePaint)
        if (body.isNotEmpty()) {
            bodyPaint.alpha = a
            val b = TextUtils.ellipsize(body.toString().replace('\n', ' '), bodyPaint, textW, TextUtils.TruncateAt.END)
            c.drawText(b, 0, b.length, textX, titleBase + dp(20f), bodyPaint)
        }
    }

    private fun drawCharging(c: Canvas, a: Int) {
        val e = expanded
        val pad = dp(16f)
        val base = e.centerY() + chargePaint.textSize / 3
        chargePaint.alpha = a
        c.drawText("Đang sạc", e.left + pad, base, chargePaint)

        // Battery glyph on the right, percentage before it.
        val bw = dp(26f); val bh = dp(13f)
        val bRight = e.right - pad - dp(3f)
        val bRect = RectF(bRight - bw, e.centerY() - bh / 2, bRight, e.centerY() + bh / 2)
        strokePaint.color = green; strokePaint.alpha = (a * 0.6f).toInt()
        c.drawRoundRect(bRect, dp(4f), dp(4f), strokePaint)
        fillPaint.color = green; fillPaint.alpha = (a * 0.6f).toInt()
        c.drawRoundRect(RectF(bRight + dp(1f), e.centerY() - dp(3f), bRight + dp(3f), e.centerY() + dp(3f)), dp(1f), dp(1f), fillPaint)
        fillPaint.alpha = a
        val inset = dp(2.5f)
        val fillW = (bw - 2 * inset) * (chargeLevel.coerceIn(0, 100) / 100f)
        c.drawRoundRect(RectF(bRect.left + inset, bRect.top + inset, bRect.left + inset + fillW, bRect.bottom - inset), dp(2f), dp(2f), fillPaint)
        val pct = "$chargeLevel%"
        c.drawText(pct, bRect.left - dp(8f) - chargePaint.measureText(pct), base, chargePaint)
    }
}
