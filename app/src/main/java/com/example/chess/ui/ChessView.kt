package com.example.chess.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.example.chess.engine.*
import kotlin.math.min

class ChessView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        /** Викликається одразу після того, як гравець (людина) зробив хід. Передає сам хід і його SAN-запис. */
        fun onHumanMoveMade(move: Move, san: String)
        /** Потрібно показати гравцю вибір фігури для перетворення пішака. */
        fun onPromotionNeeded(color: Int, onChosen: (Int) -> Unit)
    }

    var board: Board = Board().apply { setupInitial() }
    var listener: Listener? = null
    var interactionEnabled = true
    var humanColor = WHITE

    /** Останній зроблений хід (людиною чи AI) — підсвічується на дошці. Можна виставляти ззовні (напр. після ходу AI). */
    var lastMove: Move? = null
        set(value) {
            field = value
            invalidate()
        }

    private var selectedSquare = -1
    private var legalTargetsForSelected: List<Move> = emptyList()
    private var cellSize = 0f

    private val lightColor = Color.parseColor("#EEEED2")
    private val darkColor = Color.parseColor("#769656")
    private val selectedColor = Color.parseColor("#F6F669")
    private val targetColor = Color.parseColor("#66000000")
    private val checkColor = Color.parseColor("#E06666")
    private val lastMoveColor = Color.parseColor("#809ECAE8")

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val piecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val whiteGlyphs = mapOf(
        PAWN to "\u2659", KNIGHT to "\u2658", BISHOP to "\u2657",
        ROOK to "\u2656", QUEEN to "\u2655", KING to "\u2654"
    )
    private val blackGlyphs = mapOf(
        PAWN to "\u265F", KNIGHT to "\u265E", BISHOP to "\u265D",
        ROOK to "\u265C", QUEEN to "\u265B", KING to "\u265A"
    )

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cellSize = min(w, h) / 8f
        piecePaint.textSize = cellSize * 0.75f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val checkedKingSq = if (board.isInCheck(board.sideToMove)) board.findKing(board.sideToMove) else -1
        val lm = lastMove

        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val sq = row * 8 + col
                val isLight = (row + col) % 2 == 0
                paint.color = if (isLight) lightColor else darkColor
                val left = col * cellSize
                val top = row * cellSize
                canvas.drawRect(left, top, left + cellSize, top + cellSize, paint)

                if (lm != null && (sq == lm.from || sq == lm.to)) {
                    paint.color = lastMoveColor
                    canvas.drawRect(left, top, left + cellSize, top + cellSize, paint)
                }
                if (sq == checkedKingSq) {
                    paint.color = checkColor
                    canvas.drawRect(left, top, left + cellSize, top + cellSize, paint)
                }
                if (sq == selectedSquare) {
                    paint.color = selectedColor
                    canvas.drawRect(left, top, left + cellSize, top + cellSize, paint)
                }
            }
        }

        // підсвітка легальних ходів
        paint.color = targetColor
        for (m in legalTargetsForSelected) {
            val row = m.to / 8; val col = m.to % 8
            val cx = col * cellSize + cellSize / 2
            val cy = row * cellSize + cellSize / 2
            canvas.drawCircle(cx, cy, cellSize * 0.15f, paint)
        }

        // фігури
        for (sq in 0 until 64) {
            val piece = board.squares[sq]
            if (piece == 0) continue
            val row = sq / 8; val col = sq % 8
            val glyph = if (piece > 0) whiteGlyphs[piece] else blackGlyphs[-piece]
            val cx = col * cellSize + cellSize / 2
            val cy = row * cellSize + cellSize / 2 - (piecePaint.descent() + piecePaint.ascent()) / 2
            piecePaint.color = Color.BLACK
            canvas.drawText(glyph ?: "", cx, cy, piecePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN) return true
        if (!interactionEnabled) return true
        if (cellSize <= 0f) return true

        val col = (event.x / cellSize).toInt().coerceIn(0, 7)
        val row = (event.y / cellSize).toInt().coerceIn(0, 7)
        val tappedSq = row * 8 + col

        if (selectedSquare == -1) {
            val piece = board.squares[tappedSq]
            if (piece != 0 && board.colorAt(tappedSq) == board.sideToMove && board.sideToMove == humanColor) {
                selectedSquare = tappedSq
                legalTargetsForSelected = board.legalMoves(board.sideToMove).filter { it.from == tappedSq }
                invalidate()
            }
            return true
        }

        if (tappedSq == selectedSquare) {
            selectedSquare = -1
            legalTargetsForSelected = emptyList()
            invalidate()
            return true
        }

        val matching = legalTargetsForSelected.filter { it.to == tappedSq }
        if (matching.isEmpty()) {
            // можливо, обрали іншу свою фігуру
            val piece = board.squares[tappedSq]
            if (piece != 0 && board.colorAt(tappedSq) == board.sideToMove) {
                selectedSquare = tappedSq
                legalTargetsForSelected = board.legalMoves(board.sideToMove).filter { it.from == tappedSq }
                invalidate()
            } else {
                selectedSquare = -1
                legalTargetsForSelected = emptyList()
                invalidate()
            }
            return true
        }

        if (matching.size == 1) {
            applyMove(matching[0])
        } else {
            // декілька варіантів = вибір фігури перетворення пішака
            val color = board.sideToMove
            listener?.onPromotionNeeded(color) { chosenType ->
                val chosen = matching.firstOrNull { it.promotion == chosenType } ?: matching.first()
                applyMove(chosen)
            }
        }
        return true
    }

    private fun applyMove(move: Move) {
        val baseSan = San.baseSan(board, move)
        board.makeMove(move)
        val suffix = San.checkSuffix(board, board.sideToMove)
        val fullSan = baseSan + suffix

        selectedSquare = -1
        legalTargetsForSelected = emptyList()
        lastMove = move
        invalidate()
        listener?.onHumanMoveMade(move, fullSan)
    }

    fun refresh() {
        selectedSquare = -1
        legalTargetsForSelected = emptyList()
        invalidate()
    }
}
