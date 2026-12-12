package com.pocketcat

import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/**
 * The cat's "brain": where it is, how fast it moves and what it is doing.
 *
 * Positions (x, y) are screen pixels of the top-left corner of the cat's little window.
 * Speeds are written in "design units" (the cat is drawn on a 100 x 90 grid, see CatView)
 * and multiplied by [unit] (pixels per design unit), so a bigger cat moves proportionally.
 *
 * Behaviour:
 *   SIT  -> after a few seconds: WALK (75 %) or SLEEP (25 %)
 *   WALK -> walks along the bottom of the screen, turns at the edges, then SIT
 *   SLEEP-> naps 8-20 s, then SIT
 *   tap        -> jump (AIR) + a heart
 *   drag       -> DRAGGED (follows your finger)
 *   release    -> AIR with the speed of your flick, falls, bounces off walls, lands -> SIT
 */
class Cat {

    enum class State { WALK, SIT, SLEEP, AIR, DRAGGED }

    companion object {
        const val WALK_SPEED = 45f    // design units / s
        const val GRAVITY = 2200f     // design units / s²
        const val JUMP_SPEED = 750f   // take-off speed of a jump
        const val JUMP_SIDE = 50f     // small forward hop while jumping
        const val BOUNCE = 0.5f       // share of speed kept after hitting a wall
        const val MAX_THROW = 3500f   // fastest possible throw
        const val HEART_TIME = 1.2f   // s a heart floats after a tap
        const val SQUASH_TIME = 0.18f // s of squash after a hard landing
    }

    var state = State.SIT
        private set
    var x = 0f
        private set
    var y = 0f
        private set
    var vy = 0f
        private set
    var facingRight = true
        private set
    var unit = 1f
        private set
    var widthPx = 1
        private set
    var heightPx = 1
        private set

    var time = 0f          // total seconds, drives blinking, tail swish, breathing
        private set
    var walkPhase = 0f     // leg cycle while walking
        private set
    var heartTimer = 0f
        private set
    var squashTimer = 0f
        private set
    var swing = 0f         // how much the cat dangles while dragged (degrees)
        private set

    private var vx = 0f
    private var stateTime = 0f
    private var stateLength = 2f
    private var placed = false
    private val rnd = Random.Default

    /** True when nothing moves fast, so the service can redraw less often (saves battery). */
    val isCalm: Boolean
        get() = (state == State.SIT || state == State.SLEEP) && heartTimer <= 0f && squashTimer <= 0f

    /** Called when the cat size changes. */
    fun resize(unitPx: Float) {
        unit = unitPx
        widthPx = (CatView.DESIGN_W * unitPx).toInt()
        heightPx = (CatView.DESIGN_H * unitPx).toInt()
    }

    /**
     * Move the cat forward in time by [dt] seconds.
     * left/top/right/bottom = the screen area the cat may use, in pixels.
     */
    fun update(dt: Float, left: Int, top: Int, right: Int, bottom: Int) {
        time += dt
        stateTime += dt
        if (heartTimer > 0f) heartTimer -= dt
        if (squashTimer > 0f) squashTimer -= dt
        swing *= 1f - min(1f, dt * 5f)

        val minX = left.toFloat()
        val maxX = (right - widthPx).toFloat().coerceAtLeast(minX)
        val ceilY = top.toFloat()
        val floorY = (bottom - heightPx).toFloat().coerceAtLeast(ceilY)

        if (!placed) {
            x = minX + rnd.nextFloat() * (maxX - minX)
            y = floorY
            placed = true
            enter(State.SIT)
        }

        when (state) {
            State.WALK -> {
                walkPhase += dt * 9f
                x += (if (facingRight) 1f else -1f) * WALK_SPEED * unit * dt
                if (x <= minX) { x = minX; facingRight = true }
                if (x >= maxX) { x = maxX; facingRight = false }
                y = floorY
                if (stateTime > stateLength) enter(State.SIT)
            }

            State.SIT -> {
                x = x.coerceIn(minX, maxX)
                y = floorY
                if (stateTime > stateLength) {
                    enter(if (rnd.nextFloat() < 0.25f) State.SLEEP else State.WALK)
                }
            }

            State.SLEEP -> {
                x = x.coerceIn(minX, maxX)
                y = floorY
                if (stateTime > stateLength) enter(State.SIT)
            }

            State.AIR -> {
                vy += GRAVITY * unit * dt
                x += vx * dt
                y += vy * dt
                if (x < minX) { x = minX; vx = abs(vx) * BOUNCE; facingRight = true }
                if (x > maxX) { x = maxX; vx = -abs(vx) * BOUNCE; facingRight = false }
                if (y < ceilY) { y = ceilY; vy = abs(vy) * BOUNCE }
                if (y >= floorY && vy >= 0f) {
                    if (vy > 900f * unit) squashTimer = SQUASH_TIME
                    y = floorY
                    vx = 0f
                    vy = 0f
                    enter(State.SIT, 0.6f + rnd.nextFloat())
                }
            }

            State.DRAGGED -> {
                x = x.coerceIn(minX, maxX)
                y = y.coerceIn(ceilY, floorY)
            }
        }
    }

    /** Tap: the cat jumps (or just shows a heart if it is already in the air). */
    fun tap() {
        heartTimer = HEART_TIME
        if (state == State.AIR || state == State.DRAGGED) return
        vy = -JUMP_SPEED * unit
        vx = (if (facingRight) 1f else -1f) * JUMP_SIDE * unit
        enter(State.AIR)
    }

    fun startDrag() {
        vx = 0f
        vy = 0f
        enter(State.DRAGGED)
    }

    /** New window position while your finger moves. */
    fun dragTo(nx: Float, ny: Float) {
        swing = (swing + (nx - x) / unit * 1.5f).coerceIn(-35f, 35f)
        x = nx
        y = ny
    }

    /** Finger lifted: the cat flies off with the speed of the flick (pixels / s). */
    fun release(flingVx: Float, flingVy: Float) {
        val cap = MAX_THROW * unit
        vx = flingVx.coerceIn(-cap, cap)
        vy = flingVy.coerceIn(-cap, cap)
        if (abs(vx) > 50f) facingRight = vx > 0f
        enter(State.AIR)
    }

    private fun enter(s: State, length: Float = lengthFor(s)) {
        if (s == State.WALK && rnd.nextFloat() < 0.5f) facingRight = !facingRight
        state = s
        stateTime = 0f
        stateLength = length
    }

    private fun lengthFor(s: State): Float = when (s) {
        State.WALK -> 3f + rnd.nextFloat() * 6f
        State.SIT -> 2f + rnd.nextFloat() * 4f
        State.SLEEP -> 8f + rnd.nextFloat() * 12f
        State.AIR, State.DRAGGED -> 0f
    }
}
