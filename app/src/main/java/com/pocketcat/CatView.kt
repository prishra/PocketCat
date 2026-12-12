package com.pocketcat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Draws the cat with plain Canvas shapes (no image files) and turns touches into
 * tap / drag / throw events.
 *
 * Everything is drawn on a 100 x 90 "design grid", facing right, feet on y = 88.
 * The canvas is scaled to the real view size and mirrored when the cat faces left.
 */
@SuppressLint("ViewConstructor")
class CatView(
    context: Context,
    private val listener: Listener,
    private val cat: Cat,
) : View(context) {

    interface Listener {
        fun onCatTapped()
        fun onDragStart()
        fun onDragTo(x: Float, y: Float)
        fun onDragEnd(vx: Float, vy: Float)
    }

    companion object {
        const val DESIGN_W = 100f
        const val DESIGN_H = 90f
        private const val FLOOR = 88f
        private val NOSE = 0xFFF28CA0.toInt()
        private val EAR_PINK = 0xFFF7B2BF.toInt()
        private val PUPIL = 0xFF1A1A1A.toInt()
        private val HEART = 0xFFFF4F81.toInt()
        private val ZZZ = 0xFF5C6BC0.toInt()
    }

    private enum class Eyes { OPEN, CLOSED, HAPPY, WIDE }

    var palette: CatPalette = CatPalette.GINGER

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val path = Path()
    private val oval = RectF()

    init {
        contentDescription = "Pet cat"
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = width / DESIGN_W

        canvas.save()
        canvas.scale(s, s)
        if (!cat.facingRight) canvas.scale(-1f, 1f, DESIGN_W / 2f, 0f)
        if (cat.squashTimer > 0f) {
            val k = cat.squashTimer / Cat.SQUASH_TIME * 0.18f
            canvas.scale(1f + k, 1f - k, DESIGN_W / 2f, FLOOR)
        }
        when (cat.state) {
            Cat.State.WALK -> drawWalking(canvas)
            Cat.State.SIT -> drawSitting(canvas)
            Cat.State.SLEEP -> drawSleeping(canvas)
            Cat.State.AIR, Cat.State.DRAGGED -> drawFlying(canvas)
        }
        canvas.restore()

        // Text and hearts are drawn without mirroring so "z" never appears backwards.
        canvas.save()
        canvas.scale(s, s)
        if (cat.state == Cat.State.SLEEP) drawZzz(canvas)
        if (cat.heartTimer > 0f) drawHeart(canvas)
        canvas.restore()
    }

    private fun drawWalking(c: Canvas) {
        val ph = cat.walkPhase
        val bob = abs(sin(ph)) * 1.6f
        val a = sin(ph) * 0.45f                    // leg swing angle (radians)
        val sway = sin(cat.time * 3f) * 4f
        tail(c, 26f, 64f - bob, 14f, 60f - bob, 8f + sway, 48f - bob, 13f + sway, 35f - bob)
        legSwing(c, 38f, 72f - bob, -a, palette.stripe)   // far legs (darker)
        legSwing(c, 66f, 72f - bob, a, palette.stripe)
        body(c, 48f, 66f - bob, 25f, 13.5f)
        legSwing(c, 33f, 74f - bob, a, palette.fur)        // near legs
        legSwing(c, 61f, 74f - bob, -a, palette.fur)
        head(c, 76f, 50f - bob, if (blinking()) Eyes.CLOSED else Eyes.OPEN)
    }

    private fun drawSitting(c: Canvas) {
        val t = cat.time
        val flick = if (t % 6f < 1.5f) sin(t * 10f) * 2.5f else 0f
        body(c, 46f, 68f, 19f, 18f)
        stroke.color = palette.stripe                      // thigh line
        stroke.strokeWidth = 2f
        path.reset()
        path.moveTo(31f, 80f)
        path.quadTo(32f, 66f, 45f, 68f)
        c.drawPath(path, stroke)
        leg(c, 63f, 70f, 63f, 85.5f, palette.stripe)      // front legs
        leg(c, 56f, 71f, 56f, 85.5f, palette.fur)
        tail(c, 30f, 82f, 38f, 88f, 60f, 88f, 74f, 82f + flick)  // wrapped round the paws
        val eyes = when {
            cat.heartTimer > 0f -> Eyes.HAPPY
            blinking() -> Eyes.CLOSED
            else -> Eyes.OPEN
        }
        head(c, 58f, 42f, eyes, earTilt = if (t % 5f < 0.25f) 18f else 0f)
    }

    private fun drawSleeping(c: Canvas) {
        val ry = 12f * (1f + 0.05f * sin(cat.time * 2.2f))   // breathing
        body(c, 46f, FLOOR - 1.5f - ry, 29f, ry)
        tail(c, 20f, 80f, 26f, 88f, 56f, 88f, 66f, 84f)
        c.save()
        c.rotate(12f, 70f, 74f)
        head(c, 70f, 74f, Eyes.CLOSED)
        c.restore()
    }

    private fun drawFlying(c: Canvas) {
        val dragged = cat.state == Cat.State.DRAGGED
        val angle = if (dragged) {
            cat.swing * (if (cat.facingRight) 1f else -1f)
        } else {
            (cat.vy / cat.unit / Cat.JUMP_SPEED * 20f).coerceIn(-22f, 22f)  // nose up going up
        }
        c.save()
        c.rotate(angle, 50f, 58f)
        if (!dragged) c.translate(-5f, 0f)   // keep the stretched-out cat inside its window
        if (dragged) {
            // Dangling: legs and tail hang down, eyes wide.
            tail(c, 26f, 62f, 18f, 70f, 16f, 78f, 20f, 86f)
            leg(c, 39f, 66f, 39f, 84f, palette.stripe)
            leg(c, 65f, 66f, 65f, 84f, palette.stripe)
            body(c, 48f, 60f, 25f, 12.5f)
            leg(c, 34f, 68f, 33f, 86f, palette.fur)
            leg(c, 60f, 68f, 61f, 86f, palette.fur)
            head(c, 76f, 46f, Eyes.WIDE)
        } else {
            // Leaping: stretched out, front paws forward, back paws behind.
            tail(c, 24f, 60f, 14f, 58f, 10f, 52f, 10f, 40f)
            leg(c, 38f, 64f, 24f, 76f, palette.stripe)
            leg(c, 66f, 64f, 80f, 74f, palette.stripe)
            body(c, 48f, 60f, 27f, 12f)
            leg(c, 33f, 66f, 18f, 79f, palette.fur)
            leg(c, 62f, 66f, 77f, 79f, palette.fur)
            head(c, 78f, 46f, if (cat.heartTimer > 0f) Eyes.HAPPY else Eyes.OPEN)
        }
        c.restore()
    }

    private fun drawZzz(c: Canvas) {
        val dir = if (cat.facingRight) 1f else -1f
        val hx = if (cat.facingRight) 74f else 26f
        for (i in 0..2) {
            val p = (cat.time * 0.45f + i / 3f) % 1f
            text.textSize = 8f + p * 7f
            text.color = ZZZ
            text.alpha = (255 * (1f - p)).toInt()
            c.drawText("z", hx + p * 14f * dir, 50f - p * 40f, text)
        }
    }

    private fun drawHeart(c: Canvas) {
        val t = 1f - cat.heartTimer / Cat.HEART_TIME
        val hx = if (cat.facingRight) 70f else 30f
        val hy = 22f - t * 16f
        val k = 0.8f + t * 0.5f
        path.reset()
        path.moveTo(hx, hy + 5f * k)
        path.cubicTo(hx - 8f * k, hy - 1f * k, hx - 4f * k, hy - 8f * k, hx, hy - 3f * k)
        path.cubicTo(hx + 4f * k, hy - 8f * k, hx + 8f * k, hy - 1f * k, hx, hy + 5f * k)
        path.close()
        fill.color = HEART
        fill.alpha = (255 * (1f - t * t)).toInt().coerceIn(0, 255)
        c.drawPath(path, fill)
        fill.alpha = 255
    }

    // ---------------------------------------------------------- body parts

    private fun body(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        fillEllipse(c, cx, cy, rx, ry, palette.fur)
        fillEllipse(c, cx + rx * 0.1f, cy + ry * 0.5f, rx * 0.6f, ry * 0.35f, palette.light) // belly
        for (i in 0..2) {                                                                     // stripes
            val sx = cx - rx * 0.45f + i * rx * 0.33f
            line(c, sx, cy - ry * 0.8f, sx - 1.5f, cy - ry * 0.25f, palette.stripe, 2.4f)
        }
        stroke.color = palette.outline
        stroke.strokeWidth = 2.2f
        ellipse(c, cx, cy, rx, ry, stroke)
    }

    private fun head(c: Canvas, cx: Float, cy: Float, eyes: Eyes, earTilt: Float = 0f) {
        ear(c, cx, cy, -1f, earTilt)
        ear(c, cx, cy, 1f, 0f)
        fillEllipse(c, cx, cy, 16f, 14f, palette.fur)
        fillEllipse(c, cx, cy + 7f, 7f, 4.5f, palette.light)            // muzzle
        line(c, cx, cy - 12.5f, cx, cy - 8f, palette.stripe, 1.8f)       // forehead stripes
        line(c, cx - 4.5f, cy - 12f, cx - 3.5f, cy - 8.5f, palette.stripe, 1.8f)
        line(c, cx + 4.5f, cy - 12f, cx + 3.5f, cy - 8.5f, palette.stripe, 1.8f)
        stroke.color = palette.outline
        stroke.strokeWidth = 2.2f
        ellipse(c, cx, cy, 16f, 14f, stroke)

        eye(c, cx - 6f, cy + 0.5f, eyes)
        eye(c, cx + 6f, cy + 0.5f, eyes)

        path.reset()                                                     // nose
        path.moveTo(cx - 1.8f, cy + 5f)
        path.lineTo(cx + 1.8f, cy + 5f)
        path.lineTo(cx, cy + 7f)
        path.close()
        fill.color = NOSE
        c.drawPath(path, fill)

        stroke.color = palette.feature                                   // mouth "w"
        stroke.strokeWidth = 1.1f
        path.reset()
        path.moveTo(cx, cy + 7f)
        path.quadTo(cx - 1.5f, cy + 9.5f, cx - 3.5f, cy + 8.2f)
        path.moveTo(cx, cy + 7f)
        path.quadTo(cx + 1.5f, cy + 9.5f, cx + 3.5f, cy + 8.2f)
        c.drawPath(path, stroke)

        for (side in floatArrayOf(-1f, 1f)) {                           // whiskers
            line(c, cx + side * 8f, cy + 6f, cx + side * 20f, cy + 4f, palette.whisker, 0.8f)
            line(c, cx + side * 8f, cy + 8f, cx + side * 20f, cy + 9.5f, palette.whisker, 0.8f)
        }
    }

    private fun ear(c: Canvas, cx: Float, cy: Float, side: Float, tilt: Float) {
        c.save()
        c.rotate(tilt * side, cx + side * 9f, cy - 10f)
        path.reset()
        path.moveTo(cx + side * 15.5f, cy - 3f)
        path.lineTo(cx + side * 13.5f, cy - 22f)
        path.lineTo(cx + side * 2.5f, cy - 12.5f)
        path.close()
        fill.color = palette.fur
        c.drawPath(path, fill)
        stroke.color = palette.outline
        stroke.strokeWidth = 2.2f
        c.drawPath(path, stroke)
        path.reset()
        path.moveTo(cx + side * 12.5f, cy - 7f)
        path.lineTo(cx + side * 12.2f, cy - 18f)
        path.lineTo(cx + side * 6f, cy - 11.5f)
        path.close()
        fill.color = EAR_PINK
        c.drawPath(path, fill)
        c.restore()
    }

    private fun eye(c: Canvas, ex: Float, ey: Float, mode: Eyes) {
        when (mode) {
            Eyes.OPEN, Eyes.WIDE -> {
                val r = if (mode == Eyes.WIDE) 3.9f else 3.3f
                fill.color = palette.eye
                c.drawCircle(ex, ey, r, fill)
                fill.color = PUPIL
                if (mode == Eyes.WIDE) c.drawCircle(ex, ey, 1.3f, fill)
                else ellipse(c, ex, ey, 1.4f, 2.7f, fill)
                fill.color = Color.WHITE
                c.drawCircle(ex + 1f, ey - 1.3f, 0.95f, fill)
                stroke.color = palette.outline
                stroke.strokeWidth = 0.9f
                c.drawCircle(ex, ey, r, stroke)
            }
            Eyes.CLOSED -> {
                stroke.color = palette.feature
                stroke.strokeWidth = 1.4f
                path.reset()
                path.moveTo(ex - 3f, ey)
                path.quadTo(ex, ey + 2.6f, ex + 3f, ey)
                c.drawPath(path, stroke)
            }
            Eyes.HAPPY -> {
                stroke.color = palette.feature
                stroke.strokeWidth = 1.4f
                path.reset()
                path.moveTo(ex - 3f, ey + 1f)
                path.quadTo(ex, ey - 3f, ex + 3f, ey + 1f)
                c.drawPath(path, stroke)
            }
        }
    }

    /** A leg hanging from the hip (hx, hy), swung by angle [a], long enough to reach the floor. */
    private fun legSwing(c: Canvas, hx: Float, hy: Float, a: Float, color: Int) {
        val len = FLOOR - 2.5f - hy
        leg(c, hx, hy, hx + sin(a) * len, hy + cos(a) * len, color)
    }

    private fun leg(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
        path.reset()
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
        tube(c, path, color, 5.5f)
    }

    private fun tail(
        c: Canvas, x0: Float, y0: Float,
        c1x: Float, c1y: Float, c2x: Float, c2y: Float, x3: Float, y3: Float,
    ) {
        path.reset()
        path.moveTo(x0, y0)
        path.cubicTo(c1x, c1y, c2x, c2y, x3, y3)
        tube(c, path, palette.fur, 5.5f)
    }

    /** A thick rounded line with an outline: used for legs and the tail. */
    private fun tube(c: Canvas, p: Path, color: Int, width: Float) {
        stroke.color = palette.outline
        stroke.strokeWidth = width + 2.6f
        c.drawPath(p, stroke)
        stroke.color = color
        stroke.strokeWidth = width
        c.drawPath(p, stroke)
    }

    private fun fillEllipse(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
        fill.color = color
        ellipse(c, cx, cy, rx, ry, fill)
    }

    private fun ellipse(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, p: Paint) {
        oval.set(cx - rx, cy - ry, cx + rx, cy + ry)
        c.drawOval(oval, p)
    }

    private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, w: Float) {
        stroke.color = color
        stroke.strokeWidth = w
        c.drawLine(x1, y1, x2, y2, stroke)
    }

    private fun blinking() = cat.time % 3.7f < 0.13f

    // ------------------------------------------------------------------ touch

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var tracker: VelocityTracker? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = e.rawX
                downRawY = e.rawY
                startX = cat.x
                startY = cat.y
                dragging = false
                tracker?.recycle()
                tracker = VelocityTracker.obtain().also { addRaw(it, e) }
            }

            MotionEvent.ACTION_MOVE -> {
                tracker?.let { addRaw(it, e) }
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!dragging && hypot(dx, dy) > touchSlop) {
                    dragging = true
                    listener.onDragStart()
                }
                if (dragging) listener.onDragTo(startX + dx, startY + dy)
            }

            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    var vx = 0f
                    var vy = 0f
                    tracker?.let {
                        addRaw(it, e)
                        it.computeCurrentVelocity(1000)   // pixels per second
                        vx = it.xVelocity
                        vy = it.yVelocity
                    }
                    listener.onDragEnd(vx, vy)
                } else {
                    performClick()
                    listener.onCatTapped()
                }
                endTouch()
            }

            MotionEvent.ACTION_CANCEL -> {
                if (dragging) listener.onDragEnd(0f, 0f)
                endTouch()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun endTouch() {
        tracker?.recycle()
        tracker = null
        dragging = false
    }

    /**
     * The window moves with the finger, so the view's own coordinates hardly change.
     * Use screen (raw) coordinates for the velocity, otherwise throws would have no speed.
     */
    private fun addRaw(t: VelocityTracker, e: MotionEvent) {
        val copy = MotionEvent.obtain(e)
        copy.setLocation(e.rawX, e.rawY)
        t.addMovement(copy)
        copy.recycle()
    }
}
