package app.himuse.office

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Animation mode per staff (v0.4.3 rules, Bishal order):
 *  WORK = afno desk ma basera computer typing, IDLE = real human jasto
 *  interaction, MEETING = meeting room table waripari, BOSS = boss desk,
 *  WAIT = login baki, desk ma parkhine. */
enum class PixelMode { WORK, IDLE, MEETING, BOSS, WAIT }

data class PixelWorker(
    val id: Long, val name: String, val color: Int,
    val loggedIn: Boolean, val bubble: String,
    val mode: PixelMode = PixelMode.IDLE,
    val level: String = "Staff",
    val speaking: Boolean = false
)

/**
 * Pixel Office with an animation state machine (v0.4.3): kaam chha bhane
 * staff afno fixed desk ma basera typing garchha, kaam chhaina bhane
 * lounge/kitchen/hallway ma real human jasto interaction, meeting huda
 * sabai member meeting table waripari baschhan (Manager/Boss head seat,
 * bolne ko palo ma bubble + haat), Boss afno room ma, login baki Zzz.
 * Path hallway/door bata jancha — furniture/wall mathi chadhdaina.
 */
class PixelOfficeView(context: Context) : View(context) {
    var workers: List<PixelWorker> = emptyList()
        set(value) { field = value; syncAgents() }
    var minimalTheme: Boolean = false
    var darkTheme: Boolean = true
    var interactive: Boolean = true
    var onWorkerTap: ((Long) -> Unit)? = null
    var onWorkerLongPress: ((Long) -> Unit)? = null
    var photos: Map<Long, Bitmap> = emptyMap()
        set(value) { field = value; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private var running = false
    private var lastFrameNs = 0L
    private var animMs = 0.0
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (lastFrameNs != 0L) {
                val dt = ((frameTimeNanos - lastFrameNs) / 1_000_000.0).coerceIn(0.0, 50.0)
                animMs += dt
                stepAgents(dt / 1000.0)
            }
            lastFrameNs = frameTimeNanos
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private val tmpRect = RectF()
    private val tmpPath = Path()
    private val srcRect = Rect()
    private var staticBitmap: Bitmap? = null
    private var staticKey = ""
    private var drawnPos: List<Triple<Long, Float, Float>> = emptyList()

    // ---------- layout (normalized 0..1) ----------
    // Work desks: fixed per staff (index order), seat tala, monitor mathi.
    private val desks = listOf(
        0.645f to 0.145f, 0.845f to 0.145f, 0.645f to 0.285f, 0.845f to 0.285f,
        0.645f to 0.395f, 0.845f to 0.395f, 0.575f to 0.145f, 0.775f to 0.145f,
        0.575f to 0.285f, 0.775f to 0.285f
    )
    private fun deskSeat(i: Int): Pair<Float, Float> {
        val d = desks[i % desks.size]; return d.first to (d.second + 0.055f)
    }
    private val bossSeat = 0.25f to 0.275f
    private val bossFront = 0.25f to 0.345f   // manager report dine thau
    private val meetCenter = 0.805f to 0.72f
    private fun meetSeat(i: Int, total: Int): Pair<Float, Float> {
        // Head seat mathi (Manager/Boss), aru table waripari.
        if (i == 0) return meetCenter.first to (meetCenter.second - 0.145f)
        val n = maxOf(1, total - 1)
        val ang = Math.PI * (0.15 + 0.7 * (i - 1).toDouble() / maxOf(1, n - 1).coerceAtLeast(1)) +
            if (n == 1) Math.PI * 0.35 else 0.0
        return (meetCenter.first + cos(ang).toFloat() * 0.115f) to
            (meetCenter.second + sin(ang).toFloat() * 0.145f)
    }
    // Idle activity spots: sofa, kitchen coffee, plant, hallway, lounge chat.
    private data class Spot(val x: Float, val y: Float, val pose: String)
    private val idleSpots = listOf(
        Spot(0.13f, 0.585f, "sit"), Spot(0.24f, 0.585f, "sit"),
        Spot(0.14f, 0.835f, "coffee"), Spot(0.27f, 0.835f, "coffee"),
        Spot(0.30f, 0.90f, "plant"), Spot(0.50f, 0.62f, "stand"),
        Spot(0.50f, 0.86f, "stand"), Spot(0.19f, 0.66f, "stretch"),
        Spot(0.44f, 0.50f, "stand"), Spot(0.56f, 0.50f, "stand")
    )
    // Waypoint graph (hallway + doors): furniture/wall avoid garne bato.
    private val nodes = mapOf(
        "hallTop" to (0.50f to 0.20f), "hallMid" to (0.50f to 0.44f),
        "hallLow" to (0.50f to 0.70f), "hallBot" to (0.50f to 0.90f),
        "bossDoor" to (0.44f to 0.20f), "workDoor" to (0.56f to 0.20f),
        "loungeDoor" to (0.40f to 0.56f), "kitchenDoor" to (0.40f to 0.84f),
        "meetDoor" to (0.60f to 0.70f), "workLow" to (0.56f to 0.40f)
    )
    private val edges = mapOf(
        "hallTop" to listOf("bossDoor", "workDoor", "hallMid"),
        "bossDoor" to listOf("hallTop"), "workDoor" to listOf("hallTop", "workLow"),
        "workLow" to listOf("workDoor", "hallMid"),
        "hallMid" to listOf("hallTop", "hallLow", "loungeDoor"),
        "loungeDoor" to listOf("hallMid", "kitchenDoor"),
        "kitchenDoor" to listOf("loungeDoor", "hallBot"),
        "hallLow" to listOf("hallMid", "hallBot", "meetDoor"),
        "meetDoor" to listOf("hallLow"), "hallBot" to listOf("hallLow", "kitchenDoor")
    )
    private fun zoneOf(x: Float, y: Float): String = when {
        x < 0.47f && y < 0.42f -> "bossDoor"
        x > 0.53f && y < 0.44f -> if (y > 0.33f) "workLow" else "workDoor"
        x < 0.38f && y < 0.70f -> "loungeDoor"
        x < 0.38f -> "kitchenDoor"
        x > 0.62f && y > 0.44f -> "meetDoor"
        y < 0.30f -> "hallTop"; y < 0.58f -> "hallMid"
        y < 0.80f -> "hallLow"; else -> "hallBot"
    }
    private fun route(from: Pair<Float, Float>, to: Pair<Float, Float>): MutableList<Pair<Float, Float>> {
        val a = zoneOf(from.first, from.second); val b = zoneOf(to.first, to.second)
        if (a == b) return mutableListOf(to)
        // BFS
        val prev = mutableMapOf<String, String?>(); val q = ArrayDeque<String>()
        prev[a] = null; q.add(a)
        while (q.isNotEmpty()) {
            val cur = q.removeFirst(); if (cur == b) break
            for (n in edges[cur].orEmpty()) if (n !in prev) { prev[n] = cur; q.add(n) }
        }
        val path = mutableListOf<Pair<Float, Float>>()
        var cur: String? = b
        val chain = mutableListOf<String>()
        while (cur != null) { chain.add(cur); cur = prev[cur] }
        chain.reverse()
        for (n in chain) nodes[n]?.let { path.add(it) }
        path.add(to)
        return path
    }

    // ---------- agents ----------
    private class Agent(var x: Float, var y: Float) {
        var mode: PixelMode = PixelMode.IDLE
        var path = mutableListOf<Pair<Float, Float>>()
        var pose = "stand"          // sit|coffee|plant|stretch|stand|type|meet|wait|chat
        var dwell = 0.0             // seconds remaining at spot
        var facing = 1f
        var walking = false
        var phase = Random.nextDouble(0.0, 6.28)
        var deskIdx = 0
        var meetIdx = 0
        var targetKey = ""
    }
    private val agents = mutableMapOf<Long, Agent>()

    private fun syncAgents() {
        val ids = workers.map { it.id }.toSet()
        agents.keys.retainAll(ids)
        var deskCounter = 0
        val meeting = workers.filter { it.mode == PixelMode.MEETING }
            .sortedByDescending { if (it.level == "Boss") 2 else if (it.level == "Manager") 1 else 0 }
        workers.forEach { w ->
            val ag = agents.getOrPut(w.id) {
                val s = deskSeat(deskCounter); Agent(s.first, s.second)
            }
            if (w.level != "Boss") ag.deskIdx = deskCounter++
            ag.meetIdx = meeting.indexOfFirst { it.id == w.id }.coerceAtLeast(0)
            if (ag.mode != w.mode) {
                ag.mode = w.mode; ag.targetKey = ""; ag.dwell = 0.0
                goToModeTarget(w, ag, meeting.size)
            }
        }
    }

    private fun goToModeTarget(w: PixelWorker, ag: Agent, meetTotal: Int) {
        val target: Pair<Float, Float>; val pose: String
        when (w.mode) {
            PixelMode.WORK -> { target = deskSeat(ag.deskIdx); pose = "type" }
            PixelMode.WAIT -> { target = deskSeat(ag.deskIdx); pose = "wait" }
            PixelMode.BOSS -> { target = bossSeat; pose = "type" }
            PixelMode.MEETING -> { target = meetSeat(ag.meetIdx, meetTotal); pose = "meet" }
            PixelMode.IDLE -> { pickIdle(w, ag); return }
        }
        val key = "${w.mode}:${target.first}:${target.second}"
        if (ag.targetKey == key && ag.path.isEmpty()) { ag.pose = pose; return }
        ag.targetKey = key; ag.pose = pose
        ag.path = route(ag.x to ag.y, target)
    }

    private fun pickIdle(w: PixelWorker, ag: Agent) {
        // Manager kahile Boss room gayera report dinchha.
        if (w.level == "Manager" && Random.nextInt(4) == 0 &&
            workers.any { it.level == "Boss" }) {
            ag.pose = "chat"; ag.dwell = Random.nextDouble(4.0, 7.0)
            ag.targetKey = "bossReport"
            ag.path = route(ag.x to ag.y, bossFront); return
        }
        // Kahile arko idle staff najik gayera kura garne (chat pair).
        val partner = workers.firstOrNull {
            it.id != w.id && it.mode == PixelMode.IDLE && agents[it.id]?.path?.isEmpty() == true
        }
        if (partner != null && Random.nextInt(3) == 0) {
            val pa = agents[partner.id]!!
            val side = if (ag.x < pa.x) -0.055f else 0.055f
            ag.pose = "chat"; ag.dwell = Random.nextDouble(4.0, 8.0)
            ag.targetKey = "chat${partner.id}"
            ag.path = route(ag.x to ag.y, (pa.x + side) to pa.y); return
        }
        val spot = idleSpots[Random.nextInt(idleSpots.size)]
        ag.pose = spot.pose; ag.dwell = Random.nextDouble(4.0, 9.0)
        ag.targetKey = "idle${spot.x}"
        ag.path = route(ag.x to ag.y, spot.x to spot.y)
    }

    private fun stepAgents(dt: Double) {
        if (dt <= 0) return
        val meetTotal = workers.count { it.mode == PixelMode.MEETING }
        for (w in workers) {
            val ag = agents[w.id] ?: continue
            if (ag.path.isNotEmpty()) {
                ag.walking = true
                val t = ag.path.first()
                val dx = t.first - ag.x; val dy = t.second - ag.y
                val dist = hypot(dx, dy)
                val speed = 0.11f // normalized/sec, natural pace
                if (dist < 0.008f) { ag.path.removeAt(0) } else {
                    val step = minOf(dist, (speed * dt).toFloat())
                    ag.x += dx / dist * step; ag.y += dy / dist * step
                    if (abs(dx) > 0.001f) ag.facing = if (dx > 0) 1f else -1f
                }
                if (ag.path.isEmpty() && w.mode == PixelMode.IDLE && ag.dwell <= 0)
                    ag.dwell = Random.nextDouble(4.0, 9.0)
            } else {
                ag.walking = false
                when (w.mode) {
                    PixelMode.IDLE -> {
                        // Chat garda partner tira face garne.
                        if (ag.pose == "chat") {
                            val partner = workers.firstOrNull {
                                it.id != w.id && agents[it.id] != null &&
                                    hypot(agents[it.id]!!.x - ag.x, agents[it.id]!!.y - ag.y) < 0.12f
                            }
                            partner?.let { ag.facing = if (agents[it.id]!!.x >= ag.x) 1f else -1f }
                        }
                        ag.dwell -= dt
                        if (ag.dwell <= 0) pickIdle(w, ag)
                    }
                    else -> goToModeTarget(w, ag, meetTotal)
                }
            }
        }
        // Separation: ek arka mathi nachadhne (seated bahek).
        val list = workers.mapNotNull { agents[it.id] }
        for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]; val b = list[j]
            if (!a.walking && !b.walking) continue
            val dx = b.x - a.x; val dy = b.y - a.y
            val d = hypot(dx, dy)
            if (d in 0.001f..0.045f) {
                val push = (0.045f - d) / 2
                a.x -= dx / d * push; a.y -= dy / d * push
                b.x += dx / d * push; b.y += dy / d * push
            }
        }
    }

    // ---------- gestures / lifecycle ----------
    private val gestures = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (!interactive) return false
                nearest(e.x, e.y)?.let { onWorkerTap?.invoke(it) }; return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (!interactive) return
                nearest(e.x, e.y)?.let { onWorkerLongPress?.invoke(it) }
            }
        })
    override fun onTouchEvent(event: MotionEvent): Boolean =
        if (!interactive) false else gestures.onTouchEvent(event) || super.onTouchEvent(event)
    private fun nearest(x: Float, y: Float): Long? {
        val density = resources.displayMetrics.density
        return drawnPos.minByOrNull { hypot(it.second - x, it.third - y) }
            ?.takeIf { hypot(it.second - x, it.third - y) < 44 * density }?.first
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); startAnim() }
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
    override fun onDetachedFromWindow() { stopAnim(); super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh); staticBitmap = null; staticKey = ""
    }

    // ---------- static floor ----------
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
    private fun drawStaticFloor(canvas: Canvas, w: Float, h: Float, density: Float) {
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
        fun desk(cx: Float, cy: Float, big: Boolean = false) {
            val dw = if (big) 0.20f else 0.13f
            // chair (seat tala)
            paint.color = Color.rgb(60, 60, 72)
            canvas.drawCircle(cx * w, (cy + 0.055f) * h, 10 * density, paint)
            rect(cx - dw / 2, cy - 0.028f, dw, 0.05f, Color.rgb(140, 112, 84))
            rect(cx - 0.035f, cy - 0.075f, 0.07f, 0.045f, Color.rgb(40, 48, 58), 2f)
            rect(cx - 0.028f, cy - 0.070f, 0.056f, 0.035f, Color.rgb(90, 130, 150), 1f)
            rect(cx - 0.045f, cy - 0.012f, 0.09f, 0.014f, Color.rgb(70, 70, 80), 2f) // keyboard
        }
        // Boss: rug, desk+chair, sofa
        rect(0.10f, 0.12f, 0.30f, 0.24f, Color.rgb(112, 96, 140), 6f)
        desk(0.25f, 0.22f, big = true)
        rect(0.06f, 0.32f, 0.16f, 0.06f, Color.rgb(96, 104, 120), 6f)
        plant(0.43f, 0.10f)
        // Work desks (fixed staff desks)
        desks.take(6).forEach { desk(it.first, it.second) }
        plant(0.94f, 0.08f)
        // Lounge sofa + table
        rect(0.07f, 0.52f, 0.22f, 0.11f, Color.rgb(120, 130, 170), 8f)
        rect(0.10f, 0.645f, 0.16f, 0.03f, Color.rgb(150, 110, 80))
        // Kitchen counter + table
        rect(0.05f, 0.75f, 0.29f, 0.05f, Color.rgb(120, 124, 128))
        rect(0.10f, 0.875f, 0.18f, 0.06f, Color.rgb(160, 124, 88), 5f)
        plant(0.32f, 0.93f)
        // Meeting table + chairs (seat positions sanga milne)
        paint.color = Color.rgb(60, 60, 72)
        for (i in 0 until 8) {
            val s = meetSeat(i, 8)
            canvas.drawCircle(s.first * w, s.second * h, 10 * density, paint)
        }
        paint.color = Color.rgb(70, 84, 110)
        canvas.drawOval(RectF((meetCenter.first - 0.085f) * w, (meetCenter.second - 0.105f) * h,
            (meetCenter.first + 0.085f) * w, (meetCenter.second + 0.105f) * h), paint)
        paint.color = Color.rgb(96, 112, 140)
        canvas.drawOval(RectF((meetCenter.first - 0.062f) * w, (meetCenter.second - 0.080f) * h,
            (meetCenter.first + 0.062f) * w, (meetCenter.second + 0.080f) * h), paint)
        rect(0.70f, 0.50f, 0.21f, 0.05f, Color.rgb(240, 240, 240), 3f)
        plant(0.67f, 0.93f)
    }

    // ---------- draw ----------
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density
        val key = "$width x $height $minimalTheme $darkTheme"
        if (staticBitmap == null || staticKey != key) {
            staticKey = key
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            drawStaticFloor(Canvas(bmp), w, h, density)
            staticBitmap = bmp
        }
        staticBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        // Monitor glow: kaam garne desk ko screen blink/code lines.
        for (worker in workers) {
            val ag = agents[worker.id] ?: continue
            if ((worker.mode == PixelMode.WORK || worker.mode == PixelMode.BOSS) && !ag.walking) {
                val d = if (worker.mode == PixelMode.BOSS) 0.25f to 0.22f else desks[ag.deskIdx % desks.size]
                val blink = (sin(animMs / 300.0 + ag.phase) > -0.2)
                paint.color = if (blink) Color.rgb(140, 225, 240) else Color.rgb(100, 180, 210)
                canvas.drawRect((d.first - 0.028f) * w, (d.second - 0.070f) * h,
                    (d.first + 0.028f) * w, (d.second - 0.035f) * h, paint)
                paint.color = Color.argb(160, 30, 60, 80)
                for (i in 0..2) {
                    val ly = (d.second - 0.064f + i * 0.009f) * h
                    val len = ((0.018 + 0.012 * abs(sin(animMs / 500.0 + i + ag.phase))) * w).toFloat()
                    canvas.drawRect((d.first - 0.024f) * w, ly, (d.first - 0.024f) * w + len, ly + 1.6f * density, paint)
                }
            }
        }
        val positions = mutableListOf<Triple<Long, Float, Float>>()
        val sorted = workers.sortedBy { agents[it.id]?.y ?: 0f }
        for (worker in sorted) {
            val ag = agents[worker.id] ?: continue
            val x = ag.x * w; val y = ag.y * h
            positions.add(Triple(worker.id, x, y))
            drawWorker(canvas, worker, ag, x, y, density)
        }
        drawnPos = positions
        // Name labels (overlap avoid: y anusar offset)
        val labelRects = mutableListOf<RectF>()
        for (worker in sorted) {
            val ag = agents[worker.id] ?: continue
            drawLabel(canvas, worker, ag.x * w, ag.y * h, w, density, labelRects)
        }
        // Speech bubble: meeting speaker / kaam garne / chat / Zzz — ek choti ma euta thulo,
        // sano bubble haru drawWorker bhitra.
        val speaker = workers.firstOrNull { it.mode == PixelMode.MEETING && it.speaking }
            ?: workers.firstOrNull { it.mode == PixelMode.WORK && it.bubble.isNotBlank() }
        if (speaker != null && height > 180 * density) {
            val ag = agents[speaker.id]
            if (ag != null && !ag.walking) {
                val text = if (speaker.mode == PixelMode.MEETING && speaker.bubble.isBlank())
                    "…" else speaker.bubble
                if (text.isNotBlank()) drawBubble(canvas, text, ag.x * w, ag.y * h, w, density)
            }
        }
    }

    private fun drawWorker(canvas: Canvas, worker: PixelWorker, ag: Agent,
                           x: Float, y: Float, density: Float) {
        val s = 6.2f * density
        val seated = !ag.walking && ag.pose in listOf("type", "wait", "meet", "sit")
        val walkBob = if (ag.walking) abs(sin(animMs / 130.0 + ag.phase)).toFloat() * 2.2f * density else 0f
        val nod = if (ag.pose == "meet" && !worker.speaking && !ag.walking)
            (sin(animMs / 600.0 + ag.phase) * 1.0 * density).toFloat() else 0f
        val top = y - (if (seated) 4.6f else 6f) * s - walkBob + nod
        fun px(dx: Float, dy: Float, dw: Float, dh: Float, color: Int) {
            paint.color = color
            canvas.drawRect(x + dx * s, top + dy * s, x + (dx + dw) * s, top + (dy + dh) * s, paint)
        }
        paint.color = Color.argb(60, 0, 0, 0)
        canvas.drawOval(RectF(x - 3 * s, y + 2.4f * s, x + 3 * s, y + 3.5f * s), paint)
        val legSwing = if (ag.walking) sin(animMs / 130.0 + ag.phase).toFloat() * 0.9f else 0f
        if (seated) {
            // Chair ma baseko: khutta agadi bend
            px(-1.8f, 4.0f, 1.4f, 1.0f, Color.rgb(52, 52, 72))
            px(0.4f, 4.0f, 1.4f, 1.0f, Color.rgb(52, 52, 72))
            px(-1.8f, 4.8f, 1.1f, 1.4f, Color.rgb(52, 52, 72))
            px(0.7f, 4.8f, 1.1f, 1.4f, Color.rgb(52, 52, 72))
        } else {
            px(-1.6f + legSwing * 0.5f, 4.2f, 1.3f, 2.0f, Color.rgb(52, 52, 72))
            px(0.3f - legSwing * 0.5f, 4.2f, 1.3f, 2.0f, Color.rgb(52, 52, 72))
        }
        px(-2.0f, 1.4f, 4.0f, 3.0f, worker.color)
        // Arms by pose
        val typeAlt = sin(animMs / 90.0 + ag.phase).toFloat()
        when {
            ag.walking -> {
                px(-3.0f, 1.6f + legSwing * 0.4f, 1.0f, 2.4f, worker.color)
                px(2.0f, 1.6f - legSwing * 0.4f, 1.0f, 2.4f, worker.color)
            }
            ag.pose == "type" -> {
                // Keyboard typing: duwai haat agadi, palo-palo mathi-tala
                px(-2.6f, 2.2f + typeAlt * 0.35f, 1.0f, 1.8f, worker.color)
                px(1.6f, 2.2f - typeAlt * 0.35f, 1.0f, 1.8f, worker.color)
                px(-1.9f, 3.9f + typeAlt * 0.3f, 0.9f, 0.7f, Color.rgb(244, 196, 150))
                px(1.0f, 3.9f - typeAlt * 0.3f, 0.9f, 0.7f, Color.rgb(244, 196, 150))
            }
            ag.pose == "coffee" -> {
                px(-3.0f, 1.6f, 1.0f, 2.4f, worker.color)
                px(2.0f, 1.8f, 1.0f, 1.6f, worker.color)
                px(2.2f, 3.2f, 1.1f, 1.0f, Color.WHITE) // coffee cup
                paint.color = Color.argb(120, 120, 120, 120)
                val steam = (sin(animMs / 400.0 + ag.phase) * 1.5 * density).toFloat()
                canvas.drawCircle(x + 2.7f * s + steam, top + 2.8f * s, 1.6f * density, paint)
            }
            ag.pose == "stretch" -> {
                px(-3.2f, -0.6f, 1.0f, 2.6f, worker.color)
                px(2.2f, -0.6f, 1.0f, 2.6f, worker.color)
            }
            ag.pose == "chat" || (ag.pose == "meet" && worker.speaking) -> {
                val gest = sin(animMs / 280.0 + ag.phase).toFloat() * 0.5f
                px(-3.0f, 1.6f, 1.0f, 2.4f, worker.color)
                px(2.0f, 0.6f + gest, 1.0f, 2.2f, worker.color) // haat uthayera bolne
            }
            else -> {
                px(-3.0f, 1.6f, 1.0f, 2.4f, worker.color)
                px(2.0f, 1.6f, 1.0f, 2.4f, worker.color)
            }
        }
        // Head (facing anusar aankha offset), hair
        px(-1.7f, -1.8f, 3.4f, 3.2f, Color.rgb(244, 196, 150))
        px(-1.7f, -2.6f, 3.4f, 1.2f, Color.rgb(44, 32, 26))
        if (ag.pose == "wait" && !ag.walking) {
            px(-1.0f, -0.2f, 0.7f, 0.25f, Color.rgb(30, 26, 24)) // banda aankha
            px(0.4f, -0.2f, 0.7f, 0.25f, Color.rgb(30, 26, 24))
        } else {
            val eo = ag.facing * 0.35f
            px(-1.0f + eo, -0.4f, 0.6f, 0.6f, Color.rgb(30, 26, 24))
            px(0.5f + eo, -0.4f, 0.6f, 0.6f, Color.rgb(30, 26, 24))
        }
        paint.color = if (worker.loggedIn) Color.rgb(46, 190, 110) else Color.rgb(190, 190, 190)
        canvas.drawCircle(x + 2.6f * s, top - 2.2f * s, 1.1f * density, paint)
        // Sano bubble: chat "...", wait "Zzz", meeting sunne nod matra
        val mini = when {
            ag.walking -> ""
            ag.pose == "wait" -> "Zzz"
            ag.pose == "chat" -> if (sin(animMs / 700.0 + ag.phase) > 0) "…" else "💬"
            else -> ""
        }
        if (mini.isNotEmpty()) {
            textPaint.textSize = 10.5f * density
            val tw = textPaint.measureText(mini)
            val floatY = (sin(animMs / 500.0 + ag.phase) * 2 * density).toFloat()
            paint.color = Color.argb(235, 255, 252, 246)
            canvas.drawRoundRect(RectF(x + 2.2f * s, top - 5.4f * s + floatY,
                x + 2.2f * s + tw + 12 * density, top - 5.4f * s + 17 * density + floatY),
                8 * density, 8 * density, paint)
            textPaint.color = Color.rgb(60, 52, 48)
            canvas.drawText(mini, x + 2.2f * s + tw / 2 + 6 * density,
                top - 5.4f * s + 12.5f * density + floatY, textPaint)
        }
    }

    private fun drawLabel(canvas: Canvas, worker: PixelWorker, x: Float, y: Float,
                          w: Float, density: Float, placed: MutableList<RectF>) {
        textPaint.textSize = 10.5f * density
        val label = if (worker.name.length > 9) worker.name.take(8) + "…" else worker.name
        val tw = textPaint.measureText(label)
        var left = (x - tw / 2 - 6 * density).coerceIn(2 * density, maxOf(2 * density, w - tw - 14 * density))
        var topY = y + 24 * density
        var rect = RectF(left, topY, left + tw + 12 * density, topY + 15 * density)
        var guard = 0
        while (placed.any { RectF.intersects(it, rect) } && guard < 4) {
            topY += 16 * density; guard++
            rect = RectF(left, topY, left + tw + 12 * density, topY + 15 * density)
        }
        placed.add(rect)
        paint.color = Color.argb(215, 34, 28, 34)
        canvas.drawRoundRect(rect, 8 * density, 8 * density, paint)
        textPaint.color = Color.WHITE
        canvas.drawText(label, rect.centerX(), rect.centerY() + 3.6f * density, textPaint)
        photos[worker.id]?.let { bmp ->
            val r = 10 * density
            val cx = rect.right + r * 0.6f; val cy = rect.centerY()
            if (cx + r < w) {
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
    }

    private fun drawBubble(canvas: Canvas, textIn: String, x: Float, y: Float,
                           w: Float, density: Float) {
        val text = if (textIn.length > 34) textIn.take(33) + "…" else textIn
        textPaint.textSize = 11 * density
        val tw = textPaint.measureText(text)
        val bw = tw + 20 * density; val bh = 26 * density
        val left = (x - bw / 2).coerceIn(6 * density, maxOf(6 * density, w - bw - 6 * density))
        val top = maxOf(6 * density, y - 66 * density)
        paint.color = Color.argb(242, 255, 252, 246)
        canvas.drawRoundRect(RectF(left, top, left + bw, top + bh), 12 * density, 12 * density, paint)
        tmpPath.reset()
        tmpPath.moveTo(x - 6 * density, top + bh - 2 * density)
        tmpPath.lineTo(x + 6 * density, top + bh - 2 * density)
        tmpPath.lineTo(x, top + bh + 8 * density)
        tmpPath.close()
        canvas.drawPath(tmpPath, paint)
        textPaint.color = Color.rgb(60, 52, 48)
        canvas.drawText(text, left + bw / 2, top + bh / 2 + 4 * density, textPaint)
    }
}
