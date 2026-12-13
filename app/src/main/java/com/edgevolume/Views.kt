package com.edgevolume

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout

private const val PANEL_GRAY = 0xFF303032.toInt()

/** Panelin kökü: panel dışına dokunmayı (ACTION_OUTSIDE) yakalar. */
class PanelLayout(ctx: Context, private val onTouched: () -> Unit) : LinearLayout(ctx) {
    var onOutside: (() -> Unit)? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutside?.invoke()
            return true
        }
        onTouched()
        return super.dispatchTouchEvent(ev)
    }
}

/** Uzun dikey ses çubuğu. level: 0..1 */
class SliderView(ctx: Context, private val onChange: (Float) -> Unit) : View(ctx) {
    var dragging = false
        private set
    private var level = 0f

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PANEL_GRAY }
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB0B0B0.toInt() }
    private val clip = Path()
    private val icon = ctx.getDrawable(R.drawable.ic_headphones)!!.mutate().apply { setTint(0xFF9A9A9A.toInt()) }

    fun setLevel(v: Float) {
        level = v.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = w * 0.45f
        clip.reset()
        clip.addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)
        c.save()
        c.clipPath(clip)
        c.drawRect(0f, 0f, w, h, bg)
        c.drawRect(0f, h * (1f - level), w, h, fg)
        c.restore()

        // üstteki üç nokta
        val dr = w * 0.035f
        val gap = w * 0.13f
        val cy = w * 0.33f
        for (i in -1..1) c.drawCircle(w / 2f + i * gap, cy, dr, dot)

        // alttaki kulaklık simgesi
        val s = (w * 0.34f).toInt()
        val cx = (w / 2f).toInt()
        val iy = (h - w * 0.36f).toInt()
        icon.setBounds(cx - s / 2, iy - s / 2, cx + s / 2, iy + s / 2)
        icon.draw(c)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                dragging = true
                level = (1f - e.y / height).coerceIn(0f, 1f)
                invalidate()
                onChange(level)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}

/** Yuvarlak hap şeklinde simge butonu (zil, ay). */
class IconButton(ctx: Context, iconRes: Int, onClick: () -> Unit) : View(ctx) {
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = ctx.getDrawable(iconRes)!!.mutate()
    private var active = false
    private var dim = false

    init {
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun update(active: Boolean, dim: Boolean) {
        this.active = active
        this.dim = dim
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        pill.color = if (active) Color.WHITE else PANEL_GRAY
        c.drawRoundRect(0f, 0f, w, h, h / 2f, h / 2f, pill)
        icon.setTint(
            when {
                active -> PANEL_GRAY
                dim -> 0xFF707070.toInt()
                else -> 0xFFD0D0D0.toInt()
            }
        )
        val s = (h * 0.55f).toInt()
        val cx = (w / 2f).toInt()
        val cy = (h / 2f).toInt()
        icon.setBounds(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2)
        icon.draw(c)
    }
}
