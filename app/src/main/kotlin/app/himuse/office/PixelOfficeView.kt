package app.himuse.office

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.sin

/** One real staff member drawn in the pixel office (never demo staff). */
data class PixelWorker(
    val id: Long, val name: String, val color: Int,
    val loggedIn: Boolean, val bubble: String
)

/**
 * Pixel Office floor plan (restored in v0.4.0 — Bishal: feature nahatau,
 * name rename garna milne). Boss office, work area, lounge, kitchen,
 * meeting room and hallway; animated pixel workers are the real Muse
 * account staff only. Tap a worker = open their slot, long-press =
 * rename that staff member. Drawn with Canvas, zero dependencies.
 */
class PixelOfficeView(context: Context) : View(context) {
    var workers: List<PixelWorker> = emptyList()
    var minimalTheme: Boolean = false
    var darkTheme: Boolean = true
    var interactive: Boolean = true
    var onWorkerTap: ((Long) -> Unit)? = null
    var onWorkerLongPress: ((Long) -> Unit)? = null
    /** Staff profile photos by employee id (small circle near name). */
    var photos: Map<Long, Bitmap> = emptyMap()
        set(value) { field = value; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    // Choreographer frame callback (vsync-aligned, 120Hz display ma
    // 120fps samma), delta-time based; pause off-screen.
    private var running = false
    private var lastFrameNs = 0L
    private var animTimeMs = 0.0
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (lastFrameNs != 0L) {
                val deltaMs = (frameTimeNanos - lastFrameNs) / 1_000_000.0
                animTimeMs += deltaMs.coerceIn(0.0, 50.0)
            }
            lastFrameNs = frameTimeNanos
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    // Preallocated draw objects: zero allocations in onDraw hot path.
    private val tmpRect = RectF()
    private val tmpPath = Path()
    private val srcRect = Rect()
    private var staticBitmap: Bitmap? = null
    private var staticKey = ""
    // Worker screen positions from the last draw, for tap detection.
    private var drawnPos: List<Triple<Long, Float, Float>> = emptyList()

    private val gestures = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (!interactive) return false
                nearest(e.x, e.y)?.let { onWorkerTap?.invoke(it) }
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (!interactive) return
                nearest(e.x, e.y)?.let { onWorkerLongPress?.invoke(it) }
            }
        })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return false
        return gestures.onTouchEvent(event) || super.onTouchEvent(event)
    }

    private fun nearest(x: Float, y: Float): Long? {
        val density = resources.displayMetrics.density
        return drawnPos.minByOrNull { hypot(it.second - x, it.third - y) }
            ?.takeIf { hypot(it.second - x, it.third - y) < 44 * density }?.first
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnim()
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) startAnim() else stopAnim()
    }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) startAnim() else stopAnim()
    }
    private fun startAnim() {
        if (!running && isAttachedToWindow) {
            running = true; lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }
    private fun stopAnim() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }
    override fun onDetachedFromWindow() {
        stopAnim()
        super.onDetachedFromWindow()
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        staticBitmap = null; staticKey = ""
    }

    // Room rectangles in normalized 0..1 coordinates.
    private data class Room(val x0: Float, val y0: Float, val x1: Float, val y1: Float,
                            val floor: Int, val label: String)
    private fun rooms(): List<Room> {
        val boss = if (minimalTheme) Color.rgb(242, 234, 222) else Color.rgb(214, 164, 104)
        val work = if (minimalTheme) Color.rgb(230, 238, 240) else Color.rgb(168, 186, 190)
        val lounge = if (minimalTheme) Color.rgb(244, 238, 226) else Color.rgb(224, 182, 122)
        val kitchen = if (minimalTheme) Color.rgb(238, 242, 234) else Color.rgb(206, 190, 152)
        val meet = if (minimalTheme) Color.rgb(238, 234, 244) else Color.rgb(196, 156, 116)
        return listOf(
            Room(0.03f, 0.03f, 0.47f, 0.40f, boss, "BOSS"),
            Room(0.53f, 0.03f, 0.97f, 0.42f, work, "WORK"),
            Room(0.03f, 0.44f, 0.36f, 0.68f, lounge, "LOUNGE"),
            Room(0.03f, 0.72f, 0.36f, 0.97f, kitchen, "KITCHEN"),
            Room(0.64f, 0.46f, 0.97f, 0.97f, meet, "MEETING")
        )
    }
    // Waypoints workers walk between (normalized): work desks, meeting,
    // kitchen, lounge, hallway, boss door.
    private val spots = listOf(
        0.62f to 0.16f, 0.82f to 0.20f, 0.70f to 0.34f, 0.88f to 0.36f,
        0.80f to 0.66f, 0.72f to 0.84f, 0.20f to 0.84f, 0.20f to 0.56f,
        0.50f to 0.55f, 0.50f to 0.78f
    )

    private fun drawStaticFloor(canvas: Canvas, w: Float, h: Float, density: Float) {
        // Hallway / base floor
        paint.style = Paint.Style.FILL
        paint.color = when {
            minimalTheme -> Color.rgb(226, 226, 226)
            darkTheme -> Color.rgb(110, 88, 96)
            else -> Color.rgb(176, 190, 186)
        }
        tmpRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(tmpRect, 18 * density, 18 * density, paint)
        for (r in rooms()) {
            val rect = RectF(r.x0 * w, r.y0 * h, r.x1 * w, r.y1 * h)
            paint.color = r.floor
            canvas.drawRoundRect(rect, 8 * density, 8 * density, paint)
            paint.color = Color.argb(22, 0, 0, 0)
            var y = rect.top + 12 * density
            while (y < rect.bottom - 4 * density) {
                canvas.drawRect(rect.left + 4 * density, y, rect.right - 4 * density, y + 1.5f * density, paint)
                y += 14 * density
            }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 4 * density
            paint.color = if (minimalTheme) Color.rgb(160, 160, 160) else Color.rgb(84, 60, 48)
            canvas.drawRoundRect(rect, 8 * density, 8 * density, paint)
            paint.style = Paint.Style.FILL
            // Room label pill: thulo, padhna milne (v0.4.2)
            textPaint.textSize = 12 * density
            val lw = textPaint.measureText(r.label)
            paint.color = Color.argb(200, 52, 36, 44)
            canvas.drawRoundRect(RectF(rect.centerX() - lw / 2 - 9 * density,
                rect.top + 6 * density, rect.centerX() + lw / 2 + 9 * density,
                rect.top + 27 * density), 10 * density, 10 * density, paint)
            textPaint.color = Color.WHITE
            canvas.drawText(r.label, rect.centerX(), rect.top + 21 * density, textPaint)
        }
        drawFurniture(canvas, w, h, density)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density
        // Static floor plan cached to a bitmap: per frame only blit +
        // workers/bubble draw (smooth 120fps, low overdraw).
        val key = "$width x $height $minimalTheme $darkTheme"
        if (staticBitmap == null || staticKey != key) {
            staticKey = key
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            drawStaticFloor(Canvas(bmp), w, h, density)
            staticBitmap = bmp
        }
        staticBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        // Workers (real staff only), delta-time animation clock
        val now = animTimeMs.toLong()
        val positions = mutableListOf<Triple<Long, Float, Float>>()
        workers.forEachIndexed { i, worker ->
            val (nx, ny) = workerPos(i, now)
            val x = nx * w; val y = ny * h
            positions.add(Triple(worker.id, x, y))
            drawWorker(canvas, worker, x, y, density, i, now)
        }
        drawnPos = positions
        // Speech bubble for the first worker with something to say.
        val speaker = workers.firstOrNull { it.bubble.isNotBlank() }
        if (speaker != null && height > 180 * density) {
            val pos = positions.firstOrNull { it.first == speaker.id }
            if (pos != null) drawBubble(canvas, speaker, pos.second, pos.third, w, density)
        }
    }

    private fun workerPos(index: Int, now: Long): Pair<Float, Float> {
        // Each worker cycles waypoints with their own phase; smooth walk
        // between spots, pause (typing bob) at each spot.
        val cycleMs = 9000L
        val t = ((now + index * 3700L) % cycleMs).toFloat() / cycleMs
        val seg = t * spots.size
        val i0 = seg.toInt() % spots.size
        val i1 = (i0 + 1) % spots.size
        val frac = seg - seg.toInt()
        val move = when {
            frac < 0.55f -> 0f                       // pause at spot
            frac > 0.95f -> 1f
            else -> (frac - 0.55f) / 0.40f
        }
        val ease = move * move * (3 - 2 * move)
        val a = spots[(i0 + index) % spots.size]
        val b = spots[(i1 + index) % spots.size]
        return (a.first + (b.first - a.first) * ease) to
            (a.second + (b.second - a.second) * ease)
    }

    private fun drawWorker(canvas: Canvas, worker: PixelWorker, x: Float, y: Float,
                           density: Float, index: Int, now: Long) {
        val s = 6.4f * density   // pixel unit
        val bob = (sin(now / 180.0 + index * 1.7) * 1.2 * density).toFloat()
        val top = y - 6 * s + bob
        fun px(dx: Float, dy: Float, dw: Float, dh: Float, color: Int) {
            paint.color = color
            canvas.drawRect(x + dx * s, top + dy * s, x + (dx + dw) * s, top + (dy + dh) * s, paint)
        }
        // shadow
        paint.color = Color.argb(60, 0, 0, 0)
        canvas.drawOval(RectF(x - 3 * s, y + 2.6f * s, x + 3 * s, y + 3.8f * s), paint)
        // legs, body (staff colour), arms, head, hair
        px(-1.6f, 4.2f, 1.3f, 2.0f, Color.rgb(52, 52, 72))
        px(0.3f, 4.2f, 1.3f, 2.0f, Color.rgb(52, 52, 72))
        px(-2.0f, 1.4f, 4.0f, 3.0f, worker.color)
        px(-3.0f, 1.6f, 1.0f, 2.4f, worker.color)
        px(2.0f, 1.6f, 1.0f, 2.4f, worker.color)
        px(-1.7f, -1.8f, 3.4f, 3.2f, Color.rgb(244, 196, 150))
        px(-1.7f, -2.6f, 3.4f, 1.2f, Color.rgb(44, 32, 26))
        px(-1.0f, -0.4f, 0.6f, 0.6f, Color.rgb(30, 26, 24))
        px(0.5f, -0.4f, 0.6f, 0.6f, Color.rgb(30, 26, 24))
        // login dot
        paint.color = if (worker.loggedIn) Color.rgb(46, 190, 110) else Color.rgb(190, 190, 190)
        canvas.drawCircle(x + 2.6f * s, top - 2.2f * s, 1.1f * density, paint)
        // name label pill
        textPaint.textSize = 11.5f * density
        val label = if (worker.name.length > 12) worker.name.take(11) + "…" else worker.name
        val tw = textPaint.measureText(label)
        val pill = RectF(x - tw / 2 - 6 * density, y + 4.2f * s,
            x + tw / 2 + 6 * density, y + 4.2f * s + 15 * density)
        paint.color = Color.argb(215, 34, 28, 34)
        canvas.drawRoundRect(pill, 8 * density, 8 * density, paint)
        textPaint.color = Color.WHITE
        canvas.drawText(label, x, pill.centerY() + 3.6f * density, textPaint)
        // Profile photo: sano golai photo name bubble najik
        photos[worker.id]?.let { bmp ->
            val r = 11 * density
            val cx = pill.right + r * 0.7f; val cy = pill.centerY()
            canvas.save()
            tmpPath.reset(); tmpPath.addCircle(cx, cy, r, Path.Direction.CW)
            canvas.clipPath(tmpPath)
            srcRect.set(0, 0, bmp.width, bmp.height)
            tmpRect.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawBitmap(bmp, srcRect, tmpRect, paint)
            canvas.restore()
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.6f * density
            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun drawBubble(canvas: Canvas, worker: PixelWorker, x: Float, y: Float,
                           w: Float, density: Float) {
        val text = if (worker.bubble.length > 34) worker.bubble.take(33) + "…" else worker.bubble
        textPaint.textSize = 11 * density
        val tw = textPaint.measureText(text)
        val bw = tw + 20 * density; val bh = 26 * density
        var left = x - bw / 2
        left = left.coerceIn(6 * density, maxOf(6 * density, w - bw - 6 * density))
        val top = maxOf(6 * density, y - 62 * density)
        paint.color = Color.argb(242, 255, 252, 246)
        canvas.drawRoundRect(RectF(left, top, left + bw, top + bh), 12 * density, 12 * density, paint)
        // tail
        tmpPath.reset()
        tmpPath.moveTo(x - 6 * density, top + bh - 2 * density)
        tmpPath.lineTo(x + 6 * density, top + bh - 2 * density)
        tmpPath.lineTo(x, top + bh + 8 * density)
        tmpPath.close()
        canvas.drawPath(tmpPath, paint)
        textPaint.color = Color.rgb(60, 52, 48)
        canvas.drawText(text, left + bw / 2, top + bh / 2 + 4 * density, textPaint)
    }

    private fun drawFurniture(canvas: Canvas, w: Float, h: Float, density: Float) {
        fun rect(nx: Float, ny: Float, nw: Float, nh: Float, color: Int, r: Float = 3f) {
            paint.color = color
            canvas.drawRoundRect(RectF(nx * w, ny * h, (nx + nw) * w, (ny + nh) * h),
                r * density, r * density, paint)
        }
        fun plant(nx: Float, ny: Float) {
            paint.color = Color.rgb(150, 96, 64)
            canvas.drawRect(nx * w - 4 * density, ny * h, nx * w + 4 * density, ny * h + 7 * density, paint)
            paint.color = Color.rgb(64, 150, 92)
            canvas.drawCircle(nx * w, ny * h - 5 * density, 8 * density, paint)
            canvas.drawCircle(nx * w - 6 * density, ny * h - 1 * density, 5.5f * density, paint)
            canvas.drawCircle(nx * w + 6 * density, ny * h - 1 * density, 5.5f * density, paint)
        }
        // Boss office: rug, desk, sofa
        rect(0.10f, 0.12f, 0.30f, 0.20f, Color.rgb(112, 96, 140), 6f)
        rect(0.16f, 0.16f, 0.18f, 0.07f, Color.rgb(120, 84, 54))
        rect(0.06f, 0.30f, 0.16f, 0.06f, Color.rgb(96, 104, 120), 6f)
        plant(0.43f, 0.10f)
        // Work area: desks + monitors
        for ((dx, dy) in listOf(0.57f to 0.10f, 0.76f to 0.10f, 0.57f to 0.28f, 0.76f to 0.28f)) {
            rect(dx, dy, 0.16f, 0.055f, Color.rgb(140, 112, 84))
            rect(dx + 0.045f, dy - 0.035f, 0.07f, 0.045f, Color.rgb(40, 48, 58), 2f)
            rect(dx + 0.052f, dy - 0.030f, 0.056f, 0.035f, Color.rgb(120, 200, 220), 1f)
        }
        plant(0.94f, 0.08f)
        // Lounge: sofa + rug
        rect(0.07f, 0.52f, 0.22f, 0.10f, Color.rgb(120, 130, 170), 8f)
        rect(0.10f, 0.63f, 0.16f, 0.035f, Color.rgb(150, 110, 80))
        // Kitchen: counter + table
        rect(0.05f, 0.75f, 0.29f, 0.05f, Color.rgb(120, 124, 128))
        rect(0.10f, 0.86f, 0.18f, 0.07f, Color.rgb(160, 124, 88), 5f)
        plant(0.32f, 0.93f)
        // Meeting: round table + chairs
        paint.color = Color.rgb(70, 84, 110)
        canvas.drawCircle(0.805f * w, 0.72f * h, 0.085f * w, paint)
        paint.color = Color.rgb(96, 112, 140)
        canvas.drawCircle(0.805f * w, 0.72f * h, 0.062f * w, paint)
        paint.color = Color.rgb(60, 60, 72)
        for (a in 0 until 8) {
            val ang = a * Math.PI / 4
            val cx = 0.805f * w + (kotlin.math.cos(ang) * 0.105f * w).toFloat()
            val cy = 0.72f * h + (kotlin.math.sin(ang) * 0.105f * w).toFloat()
            canvas.drawCircle(cx, cy, 7 * density, paint)
        }
        rect(0.70f, 0.50f, 0.21f, 0.05f, Color.rgb(240, 240, 240), 3f)  // whiteboard
        plant(0.67f, 0.93f)
    }
}
