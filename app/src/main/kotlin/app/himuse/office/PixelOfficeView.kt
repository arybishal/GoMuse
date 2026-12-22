package app.himuse.office

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.sin

data class OfficeWorker(val name: String, val color: Int, val status: String)

/** Pixel-art office floor plan drawn on Canvas. Workers bob/walk in place
 *  around their desks; tapping a worker reports them via [onTap]. */
class PixelOfficeView(context: Context) : View(context) {
    var workers: List<OfficeWorker> = emptyList()
    var bubbleText: String = "No report yet"
    var onTap: ((OfficeWorker) -> Unit)? = null
    private var tick = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val workerPos = mutableListOf<Pair<Float, Float>>()

    init { isClickable = true }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); postInvalidateDelayed(90) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow() }

    private fun rr(c: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
        p.style = Paint.Style.FILL; p.color = color
        c.drawRoundRect(RectF(x, y, x + w, y + h), r, r, p)
    }
    private fun outline(c: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, color: Int, sw: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.color = color
        c.drawRoundRect(RectF(x, y, x + w, y + h), r, r, p)
        p.style = Paint.Style.FILL
    }
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, center: Boolean = false) {
        p.color = color; p.textSize = size
        p.typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
        p.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        c.drawText(s, x, y, p)
        p.textAlign = Paint.Align.LEFT
    }
    private fun plant(c: Canvas, x: Float, y: Float, s: Float) {
        p.color = Color.rgb(74, 140, 84); c.drawCircle(x, y, s, p)
        rr(c, x - s * 0.55f, y + s * 0.8f, s * 1.1f, s * 0.9f, 3f, Color.rgb(150, 96, 64))
    }
    private fun desk(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        rr(c, x, y, w, h, 6f, Color.rgb(70, 84, 96))
        rr(c, x + 5f, y + 4f, w - 10f, h * 0.45f, 4f, Color.rgb(120, 170, 190))
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        tick += 0.09f
        // floor
        rr(c, 2f, 2f, w - 4, h - 4, 34f, Color.rgb(238, 226, 205))
        outline(c, 2f, 2f, w - 4, h - 4, 34f, Color.rgb(90, 60, 50), 5f)
        val u = w / 100f; val v = h / 100f
        // rooms: boss, work, lounge, kitchen, meeting
        rr(c, 3 * u, 3 * v, 42 * u, 42 * v, 12f, Color.rgb(196, 150, 104))
        rr(c, 51 * u, 3 * v, 46 * u, 45 * v, 12f, Color.rgb(150, 164, 168))
        rr(c, 3 * u, 48 * v, 42 * u, 23 * v, 12f, Color.rgb(222, 196, 160))
        rr(c, 3 * u, 74 * v, 42 * u, 23 * v, 12f, Color.rgb(206, 178, 140))
        rr(c, 51 * u, 70 * v, 46 * u, 27 * v, 12f, Color.rgb(188, 152, 112))
        for (r in listOf(
            floatArrayOf(3f, 3f, 42f, 42f), floatArrayOf(51f, 3f, 46f, 45f),
            floatArrayOf(3f, 48f, 42f, 23f), floatArrayOf(3f, 74f, 42f, 23f),
            floatArrayOf(51f, 70f, 46f, 27f)))
            outline(c, r[0] * u, r[1] * v, r[2] * u, r[3] * v, 12f, Color.rgb(110, 82, 62), 3.5f)
        rr(c, 46.5f * u, 3 * v, 3 * u, 94 * v, 4f, Color.rgb(120, 112, 116)) // hallway
        // furniture
        rr(c, 12 * u, 14 * v, 24 * u, 12 * v, 10f, Color.rgb(96, 70, 52)) // boss desk
        rr(c, 16 * u, 17 * v, 16 * u, 6 * v, 6f, Color.rgb(70, 110, 84))
        desk(c, 55 * u, 8 * v, 11 * u, 6 * v); desk(c, 69 * u, 8 * v, 11 * u, 6 * v); desk(c, 83 * u, 8 * v, 11 * u, 6 * v)
        desk(c, 55 * u, 34 * v, 11 * u, 6 * v); desk(c, 69 * u, 34 * v, 11 * u, 6 * v); desk(c, 83 * u, 34 * v, 11 * u, 6 * v)
        rr(c, 8 * u, 55 * v, 12 * u, 8 * v, 8f, Color.rgb(140, 104, 74))
        rr(c, 26 * u, 55 * v, 12 * u, 8 * v, 8f, Color.rgb(140, 104, 74))
        rr(c, 8 * u, 82 * v, 12 * u, 8 * v, 8f, Color.rgb(140, 104, 74))
        rr(c, 26 * u, 82 * v, 12 * u, 8 * v, 8f, Color.rgb(140, 104, 74))
        p.color = Color.rgb(70, 78, 96)
        c.drawOval(RectF(60 * u, 76 * v, 88 * u, 92 * v), p)
        outline(c, 60 * u, 76 * v, 28 * u, 16 * v, 40f, Color.rgb(50, 56, 72), 3f)
        plant(c, 7 * u, 8 * v, 2.6f * u); plant(c, 41 * u, 40 * v, 2.6f * u)
        plant(c, 7 * u, 64 * v, 2.6f * u); plant(c, 93 * u, 64 * v, 2.6f * u)
        text(c, "BOSS", 6 * u, 9 * v, 3.2f * u, Color.rgb(110, 78, 54), bold = true)
        text(c, "WORK", 54 * u, 7 * v, 3.2f * u, Color.rgb(70, 84, 92), bold = true)
        text(c, "LOUNGE", 6 * u, 53 * v, 3.2f * u, Color.rgb(130, 102, 70), bold = true)
        text(c, "KITCHEN", 6 * u, 79 * v, 3.2f * u, Color.rgb(130, 102, 70), bold = true)
        text(c, "MEETING", 54 * u, 75 * v, 3.2f * u, Color.rgb(110, 78, 54), bold = true)
        // workers at anchor points, gentle walking bob
        val anchors = listOf(
            62f to 24f, 88f to 42f, 38f to 60f, 92f to 70f,
            24f to 30f, 76f to 24f, 16f to 88f, 74f to 84f,
            62f to 42f, 32f to 64f, 88f to 24f, 48f to 52f)
        workerPos.clear()
        workers.forEachIndexed { i, worker ->
            val a = anchors[i % anchors.size]
            val wx = a.first * u + sin(tick * 1.4f + i * 1.7f) * 1.6f * u
            val wy = a.second * v + sin(tick * 2.2f + i * 2.3f) * 0.7f * v
            workerPos.add(wx to wy)
            val s = 3.4f * u
            rr(c, wx - s * 0.42f, wy - s * 1.15f, s * 0.84f, s * 0.84f, 4f, Color.rgb(255, 214, 178)) // head
            rr(c, wx - s * 0.42f, wy - s * 1.15f, s * 0.84f, s * 0.3f, 4f, Color.rgb(45, 38, 42))   // hair
            rr(c, wx - s * 0.5f, wy - s * 0.3f, s, s, 5f, worker.color)                            // body
            // name pill
            val label = worker.name
            p.textSize = 3.4f * u; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
            val tw = p.measureText(label) + 3.4f * u
            rr(c, wx - tw / 2, wy + s * 0.85f, tw, 5.2f * v, 14f, Color.argb(228, 30, 24, 30))
            text(c, label, wx, wy + s * 0.85f + 4.1f * v, 3.4f * u, Color.WHITE, bold = true, center = true)
        }
        // speech bubble
        val bt = if (bubbleText.length > 34) bubbleText.take(33) + "…" else bubbleText
        p.textSize = 3.6f * u; p.typeface = android.graphics.Typeface.DEFAULT
        val bw = p.measureText("●  $bt") + 6 * u
        val bx = (w - bw - 3 * u).coerceAtLeast(3 * u); val by = 51 * v
        rr(c, bx, by, bw, 8.5f * v, 30f, Color.rgb(255, 250, 244))
        text(c, "●  $bt", bx + bw / 2, by + 5.6f * v, 3.6f * u, Color.rgb(70, 58, 62), center = true)
        postInvalidateDelayed(90)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) {
            val u = width / 100f
            var best = -1; var bestD = Float.MAX_VALUE
            workerPos.forEachIndexed { i, pos ->
                val dx = e.x - pos.first; val dy = e.y - pos.second
                val dist = dx * dx + dy * dy
                if (dist < bestD) { bestD = dist; best = i }
            }
            if (best >= 0 && bestD < (16 * u) * (16 * u)) {
                workers.getOrNull(best)?.let { onTap?.invoke(it); return true }
            }
        }
        return super.onTouchEvent(e)
    }
}
