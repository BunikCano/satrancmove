package com.satrancasistani.app

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color as CColor
import androidx.compose.ui.graphics.Path as CPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// ---------- SATRANÇ MOTORU ----------
data class Move(val from: Int, val to: Int, val promo: Int = 0, val ep: Boolean = false)
data class Undo(val cap: Int, val cast: Int, val ep: Int, val half: Int, val full: Int)

class Chess {
    val b = IntArray(64)
    var wt = true
    var cast = 15
    var ep = -1
    var half = 0
    var full = 1

    fun clone(): Chess {
        val c = Chess()
        b.copyInto(c.b)
        c.wt = wt; c.cast = cast; c.ep = ep; c.half = half; c.full = full
        return c
    }

    fun loadFen(fen: String): Boolean {
        b.fill(0)
        val parts = fen.trim().split(Regex("\\s+"))
        if (parts.size < 2) return false
        val rows = parts[0].split("/")
        if (rows.size != 8) return false
        val map = mapOf(
            'p' to -1, 'n' to -2, 'b' to -3, 'r' to -4, 'q' to -5, 'k' to -6,
            'P' to 1, 'N' to 2, 'B' to 3, 'R' to 4, 'Q' to 5, 'K' to 6
        )
        for (r in 0..7) {
            var c = 0
            for (ch in rows[r]) {
                if (ch.isDigit()) c += ch - '0'
                else {
                    if (c > 7) return false
                    b[r * 8 + c] = map[ch] ?: return false
                    c++
                }
            }
            if (c != 8) return false
        }
        wt = parts[1].startsWith("w")
        cast = 0
        if (parts.size > 2) {
            if ('K' in parts[2]) cast = cast or 1
            if ('Q' in parts[2]) cast = cast or 2
            if ('k' in parts[2]) cast = cast or 4
            if ('q' in parts[2]) cast = cast or 8
        }
        ep = if (parts.size > 3 && parts[3].length == 2) {
            val f = parts[3][0] - 'a'
            val r = 8 - (parts[3][1] - '0')
            if (f in 0..7 && r in 0..7) r * 8 + f else -1
        } else -1
        half = parts.getOrNull(4)?.toIntOrNull() ?: 0
        full = parts.getOrNull(5)?.toIntOrNull() ?: 1
        return true
    }

    fun toFen(): String {
        val sb = StringBuilder()
        for (r in 0..7) {
            var empty = 0
            for (c in 0..7) {
                val p = b[r * 8 + c]
                if (p == 0) empty++
                else {
                    if (empty > 0) { sb.append(empty); empty = 0 }
                    sb.append(when (p) {
                        1 -> 'P'; 2 -> 'N'; 3 -> 'B'; 4 -> 'R'; 5 -> 'Q'; 6 -> 'K'
                        -1 -> 'p'; -2 -> 'n'; -3 -> 'b'; -4 -> 'r'; -5 -> 'q'; else -> 'k'
                    })
                }
            }
            if (empty > 0) sb.append(empty)
            if (r < 7) sb.append('/')
        }
        sb.append(if (wt) " w " else " b ")
        val cr = StringBuilder()
        if ((cast and 1) != 0) cr.append('K')
        if ((cast and 2) != 0) cr.append('Q')
        if ((cast and 4) != 0) cr.append('k')
        if ((cast and 8) != 0) cr.append('q')
        sb.append(if (cr.isEmpty()) "-" else cr.toString())
        sb.append(' ')
        sb.append(if (ep == -1) "-" else sqName(ep))
        sb.append(" $half $full")
        return sb.toString()
    }

    fun attacked(sq: Int, byWhite: Boolean): Boolean {
        val r = sq / 8; val c = sq % 8
        if (byWhite) {
            if (c < 7 && r < 7 && b[sq + 9] == 1) return true
            if (c > 0 && r < 7 && b[sq + 7] == 1) return true
        } else {
            if (c > 0 && r > 0 && b[sq - 9] == -1) return true
            if (c < 7 && r > 0 && b[sq - 7] == -1) return true
        }
        val nd = intArrayOf(-2, -2, -1, -1, 1, 1, 2, 2)
        val nc = intArrayOf(-1, 1, -2, 2, -2, 2, -1, 1)
        val nt = if (byWhite) 2 else -2
        for (i in 0..7) {
            val rr = r + nd[i]; val cc = c + nc[i]
            if (rr in 0..7 && cc in 0..7 && b[rr * 8 + cc] == nt) return true
        }
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val rr = r + dr; val cc = c + dc
            if (rr in 0..7 && cc in 0..7 && b[rr * 8 + cc] == (if (byWhite) 6 else -6)) return true
        }
        val rDirs = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        val rq = if (byWhite) intArrayOf(4, 5) else intArrayOf(-4, -5)
        for ((dr, dc) in rDirs) {
            var rr = r + dr; var cc = c + dc
            while (rr in 0..7 && cc in 0..7) {
                val p = b[rr * 8 + cc]
                if (p != 0) {
                    if (p == rq[0] || p == rq[1]) return true
                    break
                }
                rr += dr; cc += dc
            }
        }
        val bDirs = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        val bq = if (byWhite) intArrayOf(3, 5) else intArrayOf(-3, -5)
        for ((dr, dc) in bDirs) {
            var rr = r + dr; var cc = c + dc
            while (rr in 0..7 && cc in 0..7) {
                val p = b[rr * 8 + cc]
                if (p != 0) {
                    if (p == bq[0] || p == bq[1]) return true
                    break
                }
                rr += dr; cc += dc
            }
        }
        return false
    }

    fun inCheck(white: Boolean): Boolean {
        val k = if (white) 6 else -6
        var ks = -1
        for (i in 0..63) if (b[i] == k) { ks = i; break }
        return ks != -1 && attacked(ks, !white)
    }

    fun pseudoMoves(): List<Move> {
        val out = ArrayList<Move>(64)
        val sw = wt
        for (sq in 0..63) {
            val p = b[sq]
            if (p == 0 || (p > 0) != sw) continue
            val r = sq / 8; val c = sq % 8
            when (abs(p)) {
                1 -> {
                    val dir = if (p > 0) -1 else 1
                    val startRow = if (p > 0) 6 else 1
                    val promoRow = if (p > 0) 0 else 7
                    val r1 = r + dir
                    if (r1 in 0..7) {
                        val f1 = r1 * 8 + c
                        if (b[f1] == 0) {
                            if (r1 == promoRow) {
                                for (pr in intArrayOf(5, 4, 3, 2)) out.add(Move(sq, f1, if (p > 0) pr else -pr))
                            } else {
                                out.add(Move(sq, f1))
                                if (r == startRow) {
                                    val f2 = (r + dir * 2) * 8 + c
                                    if (b[f2] == 0) out.add(Move(sq, f2))
                                }
                            }
                        }
                        for (dc in intArrayOf(-1, 1)) {
                            val cc = c + dc
                            if (cc in 0..7) {
                                val t = r1 * 8 + cc
                                if ((b[t] != 0 && (b[t] > 0) != sw) || t == ep) {
                                    val isEp = t == ep && b[t] == 0
                                    if (r1 == promoRow) {
                                        for (pr in intArrayOf(5, 4, 3, 2)) out.add(Move(sq, t, if (p > 0) pr else -pr, isEp))
                                    } else out.add(Move(sq, t, 0, isEp))
                                }
                            }
                        }
                    }
                }
                2 -> {
                    val dr = intArrayOf(-2, -2, -1, -1, 1, 1, 2, 2)
                    val dc = intArrayOf(-1, 1, -2, 2, -2, 2, -1, 1)
                    for (i in 0..7) {
                        val rr = r + dr[i]; val cc = c + dc[i]
                        if (rr in 0..7 && cc in 0..7) {
                            val t = rr * 8 + cc
                            if (b[t] == 0 || (b[t] > 0) != sw) out.add(Move(sq, t))
                        }
                    }
                }
                3, 4, 5 -> {
                    val dirs = when (abs(p)) {
                        3 -> arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
                        4 -> arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
                        else -> arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1)
                    }
                    for ((dr, dc) in dirs) {
                        var rr = r + dr; var cc = c + dc
                        while (rr in 0..7 && cc in 0..7) {
                            val t = rr * 8 + cc
                            if (b[t] == 0) out.add(Move(sq, t))
                            else {
                                if ((b[t] > 0) != sw) out.add(Move(sq, t))
                                break
                            }
                            rr += dr; cc += dc
                        }
                    }
                }
                6 -> {
                    for (dr in -1..1) for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val rr = r + dr; val cc = c + dc
                        if (rr in 0..7 && cc in 0..7) {
                            val t = rr * 8 + cc
                            if (b[t] == 0 || (b[t] > 0) != sw) out.add(Move(sq, t))
                        }
                    }
                    if (p > 0 && sq == 60 && !attacked(60, false)) {
                        if ((cast and 1) != 0 && b[61] == 0 && b[62] == 0 && !attacked(61, false) && !attacked(62, false) && b[63] == 4) out.add(Move(60, 62))
                        if ((cast and 2) != 0 && b[59] == 0 && b[58] == 0 && b[57] == 0 && !attacked(59, false) && !attacked(58, false) && b[56] == 4) out.add(Move(60, 58))
                    }
                    if (p < 0 && sq == 4 && !attacked(4, true)) {
                        if ((cast and 4) != 0 && b[5] == 0 && b[6] == 0 && !attacked(5, true) && !attacked(6, true) && b[7] == -4) out.add(Move(4, 6))
                        if ((cast and 8) != 0 && b[3] == 0 && b[2] == 0 && b[1] == 0 && !attacked(3, true) && !attacked(2, true) && b[0] == -4) out.add(Move(4, 2))
                    }
                }
            }
        }
        return out
    }

    fun makeMove(m: Move): Undo {
        val u = Undo(b[m.to], cast, ep, half, full)
        val p = b[m.from]
        b[m.to] = p; b[m.from] = 0
        if (m.ep) {
            val capSq = if (p > 0) m.to + 8 else m.to - 8
            u.cap = b[capSq]; b[capSq] = 0
        }
        if (m.promo != 0) b[m.to] = m.promo
        if (p == 6 && m.from == 60 && m.to == 62) { b[61] = b[63]; b[63] = 0 }
        if (p == 6 && m.from == 60 && m.to == 58) { b[59] = b[56]; b[56] = 0 }
        if (p == -6 && m.from == 4 && m.to == 6) { b[5] = b[7]; b[7] = 0 }
        if (p == -6 && m.from == 4 && m.to == 2) { b[3] = b[0]; b[0] = 0 }
        if (p == 6) cast = cast and 12
        if (p == -6) cast = cast and 3
        if (m.from == 63 || m.to == 63) cast = cast and 14
        if (m.from == 56 || m.to == 56) cast = cast and 13
        if (m.from == 7 || m.to == 7) cast = cast and 11
        if (m.from == 0 || m.to == 0) cast = cast and 7
        ep = if (abs(p) == 1 && abs(m.to - m.from) == 16) (m.from + m.to) / 2 else -1
        half = if (abs(p) == 1 || u.cap != 0) 0 else half + 1
        if (!wt) full++
        wt = !wt
        return u
    }

    fun unmakeMove(m: Move, u: Undo) {
        wt = !wt
        cast = u.cast; ep = u.ep; half = u.half; full = u.full
        val sw = wt
        val orig = if (m.promo != 0) (if (sw) 1 else -1) else b[m.to]
        b[m.from] = orig; b[m.to] = 0
        if (m.ep) {
            val capSq = if (sw) m.to + 8 else m.to - 8
            b[capSq] = u.cap
        } else b[m.to] = u.cap
        if (orig == 6 && m.from == 60 && m.to == 62) { b[63] = b[61]; b[61] = 0 }
        if (orig == 6 && m.from == 60 && m.to == 58) { b[56] = b[59]; b[59] = 0 }
        if (orig == -6 && m.from == 4 && m.to == 6) { b[7] = b[5]; b[5] = 0 }
        if (orig == -6 && m.from == 4 && m.to == 2) { b[0] = b[3]; b[3] = 0 }
    }

    fun legalMoves(): List<Move> {
        val res = ArrayList<Move>(64)
        for (m in pseudoMoves()) {
            val u = makeMove(m)
            if (!inCheck(!wt)) res.add(m)
            unmakeMove(m, u)
        }
        return res
    }

    fun evalWhite(): Int {
        var s = 0
        for (i in 0..63) {
            val p = b[i]
            if (p == 0) continue
            val ap = abs(p)
            val idx = if (p > 0) i else i xor 56
            val pst = when (ap) {
                1 -> PST_P[idx]; 2 -> PST_N[idx]; 3 -> PST_B[idx]
                4 -> PST_R[idx]; 5 -> PST_Q[idx]; else -> PST_K[idx]
            }
            s += if (p > 0) (VAL[ap] + pst) else -(VAL[ap] + pst)
        }
        return s
    }

    fun negamax(depth: Int, alpha: Int, beta: Int): Int {
        if (depth == 0) {
            val e = evalWhite()
            return if (wt) e else -e
        }
        val moves = legalMoves()
        if (moves.isEmpty()) return if (inCheck(wt)) -MATE + (4 - depth) else 0
        val ordered = moves.sortedByDescending { m ->
            val victim = b[m.to].let { if (it == 0) 0 else VAL[abs(it)] }
            victim * 10 - VAL[abs(b[m.from])] + (if (m.promo != 0) 800 else 0)
        }
        var best = -MATE * 2
        var a = alpha
        for (m in ordered) {
            val u = makeMove(m)
            val sc = -negamax(depth - 1, -beta, -a)
            unmakeMove(m, u)
            if (sc > best) best = sc
            if (sc > a) a = sc
            if (a >= beta) break
        }
        return best
    }

    fun findBest(depth: Int = 3): Pair<Move?, Int> {
        val moves = legalMoves()
        if (moves.isEmpty()) return null to 0
        val ordered = moves.sortedByDescending { m ->
            val victim = b[m.to].let { if (it == 0) 0 else VAL[abs(it)] }
            victim * 10 - VAL[abs(b[m.from])] + (if (m.promo != 0) 800 else 0)
        }
        var bestMove = ordered[0]
        var bestScore = -MATE * 2
        var alpha = -MATE * 2
        val whiteBefore = wt
        for (m in ordered) {
            val u = makeMove(m)
            val sc = -negamax(depth - 1, -MATE * 2, -alpha)
            unmakeMove(m, u)
            if (sc > bestScore) {
                bestScore = sc
                bestMove = m
            }
            if (sc > alpha) alpha = sc
        }
        return bestMove to (if (whiteBefore) bestScore else -bestScore)
    }

    companion object {
        const val MATE = 100000
        val VAL = intArrayOf(0, 100, 320, 330, 500, 900, 20000)
        val PST_P = intArrayOf(0,0,0,0,0,0,0,0,50,50,50,50,50,50,50,50,10,10,20,30,30,20,10,10,5,5,10,25,25,10,5,5,0,0,0,20,20,0,0,0,5,-5,-10,0,0,-10,-5,5,5,10,10,-20,-20,10,10,5,0,0,0,0,0,0,0,0)
        val PST_N = intArrayOf(-50,-40,-30,-30,-30,-30,-40,-50,-40,-20,0,0,0,0,-20,-40,-30,0,10,15,15,10,0,-30,-30,5,15,20,20,15,5,-30,-30,0,15,20,20,15,0,-30,-30,5,10,15,15,10,5,-30,-40,-20,0,5,5,0,-20,-40,-50,-40,-30,-30,-30,-30,-40,-50)
        val PST_B = intArrayOf(-20,-10,-10,-10,-10,-10,-10,-20,-10,0,0,0,0,0,0,-10,-10,0,5,10,10,5,0,-10,-10,5,5,10,10,5,5,-10,-10,0,10,10,10,10,0,-10,-10,10,10,10,10,10,10,-10,-10,5,0,0,0,0,5,-10,-20,-10,-10,-10,-10,-10,-10,-20)
        val PST_R = intArrayOf(0,0,0,0,0,0,0,0,5,10,10,10,10,10,10,5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,0,0,0,5,5,0,0,0)
        val PST_Q = intArrayOf(-20,-10,-10,-5,-5,-10,-10,-20,-10,0,0,0,0,0,0,-10,-10,0,5,5,5,5,0,-10,-5,0,5,5,5,5,0,-5,0,0,5,5,5,5,0,-5,-10,5,5,5,5,5,0,-10,-10,0,5,0,0,0,0,-10,-20,-10,-10,-5,-5,-10,-10,-20)
        val PST_K = intArrayOf(-30,-40,-40,-50,-50,-40,-40,-30,-30,-40,-40,-50,-50,-40,-40,-30,-30,-40,-40,-50,-50,-40,-40,-30,-30,-40,-40,-50,-50,-40,-40,-30,-20,-30,-30,-40,-40,-30,-30,-20,-10,-20,-20,-20,-20,-20,-20,-10,20,20,0,0,0,0,20,20,20,30,10,0,0,10,30,20)
    }
}

fun sqName(sq: Int): String {
    val c = sq % 8
    val r = sq / 8
    return "${('a' + c)}${8 - r}"
}

fun moveText(m: Move): String = "${sqName(m.from)}→${sqName(m.to)}"

fun formatScore(cp: Int): String = when {
    cp > 90000 -> "Mat (Beyaz)"
    cp < -90000 -> "Mat (Siyah)"
    cp >= 0 -> "+%.2f".format(cp / 100.0)
    else -> "%.2f".format(cp / 100.0)
}

fun pieceSymbol(p: Int): String = when (p) {
    1 -> "♙"; 2 -> "♘"; 3 -> "♗"; 4 -> "♖"; 5 -> "♕"; 6 -> "♔"
    -1 -> "♟"; -2 -> "♞"; -3 -> "♝"; -4 -> "♜"; -5 -> "♛"; -6 -> "♚"
    else -> ""
}

// ---------- OVERLAY KÖPRÜSÜ ----------
object OverlayBridge {
    @Volatile var fromSq = 52
    @Volatile var toSq = 36
    @Volatile var title = "Öneri yok"
    @Volatile var score = "0.00"
    @Volatile var hasMove = false
}

fun dpToPx(ctx: Context, dp: Int): Int =
    (dp * ctx.resources.displayMetrics.density).toInt()

// ---------- OVERLAY GÖRÜNÜMÜ ----------
class ArrowOverlayView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = dpToPx(context, 11).toFloat()
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = 0xCC11161A.toInt()
        canvas.drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), 24f, 24f, paint)
        paint.color = 0x3300E5FF
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        canvas.drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), 24f, 24f, paint)
        paint.style = Paint.Style.FILL

        canvas.drawText("✕", w - dpToPx(context, 22), dpToPx(context, 20).toFloat(), textPaint)
        canvas.drawText(OverlayBridge.title, dpToPx(context, 10), dpToPx(context, 20).toFloat(), textPaint)
        textPaint.color = 0xFF00E5FF.toInt()
        canvas.drawText("Skor: ${OverlayBridge.score}", dpToPx(context, 10), dpToPx(context, 36).toFloat(), textPaint)
        textPaint.color = android.graphics.Color.WHITE

        val top = dpToPx(context, 44).toFloat()
        val size = (w - dpToPx(context, 20)).coerceAtMost(h - top - dpToPx(context, 10))
        val left = (w - size) / 2f
        val sq = size / 8f
        for (r in 0..7) for (c in 0..7) {
            paint.color = if ((r + c) % 2 == 0) 0xFFEBECD0.toInt() else 0xFF739552.toInt()
            ft + (c + 1) * sq, top + (r + 1) * sq, paint)
        }
        if (OverlayBridge.hasMove) {
            val fx = left + (OverlayBridge.fromSq % 8 + 0.5f) * sq
            val fy = top + (OverlayBridge.fromSq / 8 + 0.5f) * sq
            val tx = left + (OverlayBridge.toSq % 8 + 0.5f) * sq
            val ty = top + (OverlayBridge.toSq / 8 + 0.5f) * sq
            paint.color = 0xCC00E5FF.toInt()
            paint.strokeWidth = sq * 0.28f
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(fx, fy, tx, ty, paint)
            paint.style = Paint.Style.FILL
            val angle = atan2((ty - fy).toDouble(), (tx - fx).toDouble())
            val head = sq * 0.55f
            val path = Path()
            path.moveTo(tx, ty)
            path.lineTo(tx - head * cos(angle - 0.5).toFloat(), ty - head * sin(angle - 0.5).toFloat())
            path.lineTo(tx - head * cos(angle + 0.5).toFloat(), ty - head * sin(angle + 0.5).toFloat())
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val lp = layoutParams as? WindowManager.LayoutParams ?: return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (event.x > width - dpToPx(context, 34) && event.y < dpToPx(context, 34)) {
                    context.stopService(Intent(context, OverlayService::class.java))
                    return true
                }
                lastX = event.rawX
                lastY = event.rawY
                dragging = true
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                lp.x += (event.rawX - lastX).toInt()
                lp.y += (event.rawY - lastY).toInt()
                lastX = event.rawX
                lastY = event.rawY
                wm.updateViewLayout(this, lp)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}

// ---------- OVERLAY SERVİSİ ----------
class OverlayService : android.app.Service() {
    companion object {
        @Volatile var isRunning = false
    }

    private lateinit var wm: WindowManager
    private lateinit var view: ArrowOverlayView
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            view.invalidate()
            handler.postDelayed(this, 300)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        view = ArrowOverlayView(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            dpToPx(this, 210), dpToPx(this, 230), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40; y = 160
        }
        wm.addView(view, lp)
        handler.post(ticker)
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(ticker)
        try { wm.removeView(view) } catch (_: Exception) {}
        super.onDestroy()
    }
}

// ---------- ANA EKRAN ----------
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = CColor(0xFF12161A),
                    surface = CColor(0xFF1E242B),
                    primary = CColor(0xFF4CAF50),
                    secondary = CColor(0xFF00E5FF)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = CColor(0xFF12161A)) {
                    AssistantScreen()
                }
            }
        }
    }
}

@Composable
fun AssistantScreen() {
    val ctx = LocalContext.current
    val chess = remember { Chess() }
    var version by remember { mutableStateOf(0) }
    var selectedSq by remember { mutableStateOf(-1) }
    var legalForSel by remember { mutableStateOf<List<Move>>(emptyList()) }
    var bestMove by remember { mutableStateOf<Move?>(null) }
    var evalStr by remember { mutableStateOf("0.00") }
    var status by remember { mutableStateOf("Başlangıç pozisyonu") }
    var thinking by remember { mutableStateOf(false) }
    val undoStack = remember { mutableStateListOf<Pair<Move, Undo>>() }
    val scope = rememberCoroutineScope()

    fun refresh() { version++ }
    fun loadStart() {
        chess.loadFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")
        undoStack.clear()
        selectedSq = -1
        legalForSel = emptyList()
        bestMove = null
        evalStr = "0.00"
        status = "Başlangıç pozisyonu"
        OverlayBridge.hasMove = false
        refresh()
    }

    val pieces = remember(version) { chess.b.copyOf() }
    val boardWhiteTurn = chess.wt
    val checkNow = remember(version) { chess.inCheck(chess.wt) }
    val movesEmpty = remember(version) { chess.legalMoves().isEmpty() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "♟ Satranç Asistanı v1",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = CColor(0xFF00E5FF)
        )
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CColor(0xFF1E242B), RoundedCornerShape(10.dp))
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Değerlendirme: $evalStr", fontWeight = FontWeight.Bold, color = CColor(0xFF4CAF50))
                val bm = bestMove
                Text(
                    if (bm != null) "Öneri: ${moveText(bm)}" else "Öneri: -",
                    fontSize = 13.sp,
                    color = CColor(0xFFB0BEC5)
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (boardWhiteTurn) "Sıra: Beyaz" else "Sıra: Siyah", fontWeight = FontWeight.Bold)
                Text(
                    when {
                        movesEmpty && checkNow -> "MAT!"
                        movesEmpty -> "PAT (Beraberlik)"
                        checkNow -> "ŞAH!"
                        else -> status
                    },
                    fontSize = 12.sp,
                    color = if (checkNow) CColor(0xFFFF5252) else CColor(0xFFB0BEC5)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .pointerInput(version, selectedSq, thinking) {
                    detectTapGestures { off ->
                        if (thinking) return@detectTapGestures
                        val sqSize = size.width / 8f
                        val c = (off.x / sqSize).toInt().coerceIn(0, 7)
                        val r = (off.y / sqSize).toInt().coerceIn(0, 7)
                        val sq = r * 8 + c
                        val p = chess.b[sq]
                        if (selectedSq == -1) {
                            if (p != 0 && (p > 0) == chess.wt) {
                                selectedSq = sq
                                legalForSel = chess.legalMoves().filter { it.from == sq }
                            }
                        } else if (selectedSq == sq) {
                            selectedSq = -1
                            legalForSel = emptyList()
                        } else {
                            val mv = legalForSel.firstOrNull { it.to == sq && it.promo == 0 }
                                ?: legalForSel.firstOrNull { it.to == sq }
                            if (mv != null) {
                                undoStack.add(mv to chess.makeMove(mv))
                                selectedSq = -1
                                legalForSel = emptyList()
                                bestMove = null
                                status = "Hamle yapıldı"
                                OverlayBridge.hasMove = false
                                refresh()
                            } else if (p != 0 && (p > 0) == chess.wt) {
                                selectedSq = sq
                                legalForSel = chess.legalMoves().filter { it.from == sq }
                            }
                        }
                    }
                }
        ) {
            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                val s = size.width / 8f
                val textP = Paint().apply {
                    isAntiAlias = true
                    textAlign = Paint.Align.CENTER
                    textSize = s * 0.74f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
                for (i in 0..63) {
                    val r = i / 8
                    val c = i % 8
                    val col = if ((r + c) % 2 == 0) CColor(0xFFEBECD0) else CColor(0xFF739552)
                    drawRect(
                        color = col,
                        topLeft = Offset(c * s, r * s),
                        size = Size(s, s)
                    )
                    if (i == selectedSq) {
                        drawRect(
                            color = CColor(0x88FFEB3B),
                            topLeft = Offset(c * s, r * s),
                            size = Size(s, s)
                        )
                    }
                    if (legalForSel.any { it.to == i }) {
                        drawCircle(
                            color = CColor(0x66000000),
                            radius = s * 0.16f,
                            center = Offset(c * s + s / 2, r * s + s / 2)
                        )
                    }
                    val p = pieces[i]
                    if (p != 0) {
                        textP.color = if (p > 0) android.graphics.Color.WHITE else 0xFF111111.toInt()
                        textP.setShadowLayer(
                            s * 0.06f, 0f, s * 0.03f,
                            if (p > 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            pieceSymbol(p),
                            c * s + s / 2,
                            r * s + s * 0.73f,
                            textP
                        )
                    }
                }
                val bm = bestMove
                if (bm != null) {
                    val fx = (bm.from % 8 + 0.5f) * s
                    val fy = (bm.from / 8 + 0.5f) * s
                    val tx = (bm.to % 8 + 0.5f) * s
                    val ty = (bm.to / 8 + 0.5f) * s
                    drawLine(
                        color = CColor(0xCC00E5FF),
                        start = Offset(fx, fy),
                        end = Offset(tx, ty),
                        strokeWidth = s * 0.18f
                    )
                    val ang = atan2((ty - fy).toDouble(), (tx - fx).toDouble())
                    val head = s * 0.42f
                    val path = CPath().apply {
                        moveTo(tx, ty)
                        lineTo(
                            tx - head * cos(ang - 0.5).toFloat(),
                            ty - head * sin(ang - 0.5).toFloat()
                        )
                        lineTo(
                            tx - head * cos(ang + 0.5).toFloat(),
                            ty - head * sin(ang + 0.5).toFloat()
                        )
                        close()
                    }
                    drawPath(path, color = CColor(0xCC00E5FF))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (thinking) return@Button
                    val moves = chess.legalMoves()
                    if (moves.isEmpty()) {
                        status = if (chess.inCheck(chess.wt)) "Mat!" else "Pat!"
                    } else {
                        thinking = true
                        status = "Düşünüyor..."
                        scope.launch {
                            val (mv, sc) = withContext(Dispatchers.Default) {
                                chess.clone().findBest(3)
                            }
                            bestMove = mv
                            evalStr = formatScore(sc)
                            status = if (mv != null) "Öneri: ${moveText(mv)}" else "Hamle yok"
                            if (mv != null) {
                                OverlayBridge.fromSq = mv.from
                                OverlayBridge.toSq = mv.to
                                OverlayBridge.title = "Öneri: ${moveText(mv)}"
                                OverlayBridge.score = formatScore(sc)
                                OverlayBridge.hasMove = true
                            }
                            thinking = false
                            refresh()
                        }
                    }
                },
                modifier = Modifier.weight(1.4f),
                colors = ButtonDefaults.buttonColors(containerColor = CColor(0xFF4CAF50))
            ) {
                Text(if (thinking) "Düşünüyor..." else "En İyi Hamle", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = {
                    if (undoStack.isNotEmpty() && !thinking) {
                        val (m, u) = undoStack.removeAt(undoStack.lastIndex)
                        chess.unmakeMove(m, u)
                        bestMove = null
                        selectedSq = -1
                        legalForSel = emptyList()
                        status = "Geri alındı"
                        OverlayBridge.hasMove = false
                        refresh()
                    }
                },
                modifier = Modifier.weight(0.8f)
            ) { Text("Geri Al") }
            OutlinedButton(
                onClick = { if (!thinking) loadStart() },
                modifier = Modifier.weight(0.8f)
            ) { Text("Sıfırla") }
        }

        Spacer(Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clip.setPrimaryClip(android.content.ClipData.newPlainText("FEN", chess.toFen()))
                    android.widget.Toast.makeText(ctx, "FEN kopyalandı", android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            ) { Text("FEN Kopyala") }

            OutlinedButton(
                onClick = {
                    val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val pasted = clip.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                    if (pasted.isNotBlank() && chess.loadFen(pasted)) {
                        undoStack.clear()
                        selectedSq = -1
                        legalForSel = emptyList()
                        bestMove = null
                        status = "FEN yüklendi"
                        OverlayBridge.hasMove = false
                        refresh()
                    } else {
                        android.widget.Toast.makeText(ctx, "Geçersiz FEN", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Panodan FEN Yükle") }
        }

        Spacer(Modifier.height(8.dp))

        Button(
            onClick = {
                if (Settings.canDrawOverlays(ctx)) {
                    if (OverlayService.isRunning) {
                        ctx.stopService(Intent(ctx, OverlayService::class.java))
                        android.widget.Toast.makeText(ctx, "Ekran üstü ok kapatıldı", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        ctx.startService(Intent(ctx, OverlayService::class.java))
                        android.widget.Toast.makeText(ctx, "Ekran üstü ok açıldı (sürükleyebilirsin)", android.widget.Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val i = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:${ctx.packageName}")
                    )
                    ctx.startActivity(i)
                    android.widget.Toast.makeText(ctx, "İzin verip tekrar bas", android.widget.Toast.LENGTH_LONG).show()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (OverlayService.isRunning) "Ekran Üstü Oku Kapat" else "Ekran Üstü Ok Aç")
        }

        Spacer(Modifier.height(6.dp))
        Text(
            "Overlay: ${if (OverlayService.isRunning) "Açık" else "Kapalı"}",
            fontSize = 11.sp,
            color = CColor(0xFF90A4AE)
        )
    }
}