package com.example.chess.engine

/**
 * Легкий шаховий рушій без сторонніх залежностей.
 * Дошка кодується як IntArray(64): 0 = пусто, знак = колір (+ білі, - чорні),
 * |значення| = тип фігури (1 пішак, 2 кінь, 3 слон, 4 тура, 5 ферзь, 6 король).
 * Індекс клітинки = row * 8 + col, row=0 -> 8-та горизонталь (чорні знизу не важливо,
 * ми завжди малюємо row=0 згори, білі внизу на row=7).
 */

const val EMPTY = 0
const val PAWN = 1
const val KNIGHT = 2
const val BISHOP = 3
const val ROOK = 4
const val QUEEN = 5
const val KING = 6

const val WHITE = 1
const val BLACK = -1

data class Move(
    val from: Int,
    val to: Int,
    val promotion: Int = EMPTY,   // тип фігури для перетворення пішака
    val isEnPassant: Boolean = false,
    val isCastleKingSide: Boolean = false,
    val isCastleQueenSide: Boolean = false,
    val capturedPiece: Int = EMPTY,
    val capturedSquare: Int = -1
)

class Board {
    val squares = IntArray(64)
    var sideToMove = WHITE
    // права рокіровки
    var whiteKingMoved = false
    var whiteRookAMoved = false
    var whiteRookHMoved = false
    var blackKingMoved = false
    var blackRookAMoved = false
    var blackRookHMoved = false
    var enPassantTarget = -1 // клітинка "за пішаком", яку можна побити en passant
    var halfMoveClock = 0
    val history = ArrayDeque<HistoryEntry>()

    data class HistoryEntry(
        val move: Move,
        val prevEnPassant: Int,
        val prevHalfMove: Int,
        val prevWK: Boolean, val prevWRA: Boolean, val prevWRH: Boolean,
        val prevBK: Boolean, val prevBRA: Boolean, val prevBRH: Boolean
    )

    fun copy(): Board {
        val b = Board()
        System.arraycopy(squares, 0, b.squares, 0, 64)
        b.sideToMove = sideToMove
        b.whiteKingMoved = whiteKingMoved
        b.whiteRookAMoved = whiteRookAMoved
        b.whiteRookHMoved = whiteRookHMoved
        b.blackKingMoved = blackKingMoved
        b.blackRookAMoved = blackRookAMoved
        b.blackRookHMoved = blackRookHMoved
        b.enPassantTarget = enPassantTarget
        b.halfMoveClock = halfMoveClock
        return b
    }

    fun setupInitial() {
        squares.fill(EMPTY)
        val backRank = intArrayOf(ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK)
        for (c in 0 until 8) {
            squares[0 * 8 + c] = -backRank[c]     // чорні на row 0
            squares[1 * 8 + c] = -PAWN
            squares[6 * 8 + c] = PAWN
            squares[7 * 8 + c] = backRank[c]       // білі на row 7
        }
        sideToMove = WHITE
        whiteKingMoved = false; whiteRookAMoved = false; whiteRookHMoved = false
        blackKingMoved = false; blackRookAMoved = false; blackRookHMoved = false
        enPassantTarget = -1
        halfMoveClock = 0
        history.clear()
    }

    fun pieceAt(sq: Int): Int = squares[sq]
    fun colorAt(sq: Int): Int {
        val p = squares[sq]
        return if (p == 0) 0 else if (p > 0) WHITE else BLACK
    }

    private fun inBounds(row: Int, col: Int) = row in 0..7 && col in 0..7

    /** Псевдо-легальні ходи (без перевірки на шах власному королю). */
    fun pseudoLegalMoves(color: Int): List<Move> {
        val moves = ArrayList<Move>()
        for (sq in 0 until 64) {
            val piece = squares[sq]
            if (piece == 0) continue
            val pieceColor = if (piece > 0) WHITE else BLACK
            if (pieceColor != color) continue
            val type = Math.abs(piece)
            val row = sq / 8
            val col = sq % 8
            when (type) {
                PAWN -> generatePawnMoves(sq, row, col, color, moves)
                KNIGHT -> generateKnightMoves(sq, row, col, color, moves)
                BISHOP -> generateSlidingMoves(sq, row, col, color, moves, DIAG_DIRS)
                ROOK -> generateSlidingMoves(sq, row, col, color, moves, STRAIGHT_DIRS)
                QUEEN -> generateSlidingMoves(sq, row, col, color, moves, ALL_DIRS)
                KING -> generateKingMoves(sq, row, col, color, moves)
            }
        }
        return moves
    }

    private fun generatePawnMoves(sq: Int, row: Int, col: Int, color: Int, moves: MutableList<Move>) {
        val dir = if (color == WHITE) -1 else 1
        val startRow = if (color == WHITE) 6 else 1
        val promoRow = if (color == WHITE) 0 else 7
        val oneRow = row + dir
        if (inBounds(oneRow, col) && squares[oneRow * 8 + col] == EMPTY) {
            addPawnMoveWithPromotion(sq, oneRow * 8 + col, promoRow, oneRow, moves)
            val twoRow = row + 2 * dir
            if (row == startRow && squares[twoRow * 8 + col] == EMPTY) {
                moves.add(Move(sq, twoRow * 8 + col))
            }
        }
        for (dc in intArrayOf(-1, 1)) {
            val nc = col + dc
            if (!inBounds(oneRow, nc)) continue
            val target = oneRow * 8 + nc
            val targetPiece = squares[target]
            if (targetPiece != 0 && (if (targetPiece > 0) WHITE else BLACK) != color) {
                addPawnMoveWithPromotion(sq, target, promoRow, oneRow, moves, targetPiece)
            } else if (target == enPassantTarget && targetPiece == EMPTY) {
                val capturedSq = row * 8 + nc
                moves.add(Move(sq, target, isEnPassant = true, capturedPiece = squares[capturedSq], capturedSquare = capturedSq))
            }
        }
    }

    private fun addPawnMoveWithPromotion(from: Int, to: Int, promoRow: Int, toRow: Int, moves: MutableList<Move>, captured: Int = EMPTY) {
        if (toRow == promoRow) {
            for (promo in intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT)) {
                moves.add(Move(from, to, promotion = promo, capturedPiece = captured, capturedSquare = if (captured != EMPTY) to else -1))
            }
        } else {
            moves.add(Move(from, to, capturedPiece = captured, capturedSquare = if (captured != EMPTY) to else -1))
        }
    }

    private val KNIGHT_OFFSETS = arrayOf(
        intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, -2), intArrayOf(-1, 2),
        intArrayOf(1, -2), intArrayOf(1, 2), intArrayOf(2, -1), intArrayOf(2, 1)
    )

    private fun generateKnightMoves(sq: Int, row: Int, col: Int, color: Int, moves: MutableList<Move>) {
        for (off in KNIGHT_OFFSETS) {
            val nr = row + off[0]; val nc = col + off[1]
            if (!inBounds(nr, nc)) continue
            val target = nr * 8 + nc
            val targetPiece = squares[target]
            if (targetPiece == 0 || (if (targetPiece > 0) WHITE else BLACK) != color) {
                moves.add(Move(sq, target, capturedPiece = targetPiece, capturedSquare = if (targetPiece != 0) target else -1))
            }
        }
    }

    private val DIAG_DIRS = arrayOf(intArrayOf(-1, -1), intArrayOf(-1, 1), intArrayOf(1, -1), intArrayOf(1, 1))
    private val STRAIGHT_DIRS = arrayOf(intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, -1), intArrayOf(0, 1))
    private val ALL_DIRS = DIAG_DIRS + STRAIGHT_DIRS

    private fun generateSlidingMoves(sq: Int, row: Int, col: Int, color: Int, moves: MutableList<Move>, dirs: Array<IntArray>) {
        for (dir in dirs) {
            var nr = row + dir[0]; var nc = col + dir[1]
            while (inBounds(nr, nc)) {
                val target = nr * 8 + nc
                val targetPiece = squares[target]
                if (targetPiece == 0) {
                    moves.add(Move(sq, target))
                } else {
                    if ((if (targetPiece > 0) WHITE else BLACK) != color) {
                        moves.add(Move(sq, target, capturedPiece = targetPiece, capturedSquare = target))
                    }
                    break
                }
                nr += dir[0]; nc += dir[1]
            }
        }
    }

    private fun generateKingMoves(sq: Int, row: Int, col: Int, color: Int, moves: MutableList<Move>) {
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val nr = row + dr; val nc = col + dc
            if (!inBounds(nr, nc)) continue
            val target = nr * 8 + nc
            val targetPiece = squares[target]
            if (targetPiece == 0 || (if (targetPiece > 0) WHITE else BLACK) != color) {
                moves.add(Move(sq, target, capturedPiece = targetPiece, capturedSquare = if (targetPiece != 0) target else -1))
            }
        }
        // рокіровка
        val homeRow = if (color == WHITE) 7 else 0
        if (sq == homeRow * 8 + 4 && !isInCheck(color)) {
            val kingMoved = if (color == WHITE) whiteKingMoved else blackKingMoved
            val rookAMoved = if (color == WHITE) whiteRookAMoved else blackRookAMoved
            val rookHMoved = if (color == WHITE) whiteRookHMoved else blackRookHMoved
            if (!kingMoved) {
                // коротка (king side, col 7 rook)
                if (!rookHMoved && squares[homeRow * 8 + 5] == EMPTY && squares[homeRow * 8 + 6] == EMPTY &&
                    Math.abs(squares[homeRow * 8 + 7]) == ROOK &&
                    !isSquareAttacked(homeRow * 8 + 5, -color) && !isSquareAttacked(homeRow * 8 + 6, -color)
                ) {
                    moves.add(Move(sq, homeRow * 8 + 6, isCastleKingSide = true))
                }
                // довга (queen side, col 0 rook)
                if (!rookAMoved && squares[homeRow * 8 + 3] == EMPTY && squares[homeRow * 8 + 2] == EMPTY &&
                    squares[homeRow * 8 + 1] == EMPTY && Math.abs(squares[homeRow * 8 + 0]) == ROOK &&
                    !isSquareAttacked(homeRow * 8 + 3, -color) && !isSquareAttacked(homeRow * 8 + 2, -color)
                ) {
                    moves.add(Move(sq, homeRow * 8 + 2, isCastleQueenSide = true))
                }
            }
        }
    }

    fun isSquareAttacked(sq: Int, byColor: Int): Boolean {
        val row = sq / 8; val col = sq % 8
        // пішаки
        val pawnDir = if (byColor == WHITE) 1 else -1 // атакуючий пішак стоїть "позаду" з погляду напрямку атаки
        for (dc in intArrayOf(-1, 1)) {
            val nr = row + pawnDir; val nc = col + dc
            if (inBounds(nr, nc)) {
                val p = squares[nr * 8 + nc]
                if (p == byColor * PAWN) return true
            }
        }
        // коні
        for (off in KNIGHT_OFFSETS) {
            val nr = row + off[0]; val nc = col + off[1]
            if (inBounds(nr, nc)) {
                val p = squares[nr * 8 + nc]
                if (p == byColor * KNIGHT) return true
            }
        }
        // король
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val nr = row + dr; val nc = col + dc
            if (inBounds(nr, nc)) {
                val p = squares[nr * 8 + nc]
                if (p == byColor * KING) return true
            }
        }
        // слон/ферзь по діагоналях
        for (dir in DIAG_DIRS) {
            var nr = row + dir[0]; var nc = col + dir[1]
            while (inBounds(nr, nc)) {
                val p = squares[nr * 8 + nc]
                if (p != 0) {
                    val t = Math.abs(p)
                    if ((if (p > 0) WHITE else BLACK) == byColor && (t == BISHOP || t == QUEEN)) return true
                    break
                }
                nr += dir[0]; nc += dir[1]
            }
        }
        // тура/ферзь по прямих
        for (dir in STRAIGHT_DIRS) {
            var nr = row + dir[0]; var nc = col + dir[1]
            while (inBounds(nr, nc)) {
                val p = squares[nr * 8 + nc]
                if (p != 0) {
                    val t = Math.abs(p)
                    if ((if (p > 0) WHITE else BLACK) == byColor && (t == ROOK || t == QUEEN)) return true
                    break
                }
                nr += dir[0]; nc += dir[1]
            }
        }
        return false
    }

    fun findKing(color: Int): Int {
        for (sq in 0 until 64) if (squares[sq] == color * KING) return sq
        return -1
    }

    fun isInCheck(color: Int): Boolean {
        val kingSq = findKing(color)
        if (kingSq == -1) return false
        return isSquareAttacked(kingSq, -color)
    }

    /** Легальні ходи: псевдо-легальні, що не залишають власного короля під шахом. */
    fun legalMoves(color: Int): List<Move> {
        val pseudo = pseudoLegalMoves(color)
        val legal = ArrayList<Move>()
        for (m in pseudo) {
            makeMove(m)
            if (!isInCheck(color)) legal.add(m)
            unmakeMove()
        }
        return legal
    }

    fun makeMove(m: Move) {
        val movingPiece = squares[m.from]
        val color = if (movingPiece > 0) WHITE else BLACK
        history.addLast(
            HistoryEntry(
                m, enPassantTarget, halfMoveClock,
                whiteKingMoved, whiteRookAMoved, whiteRookHMoved,
                blackKingMoved, blackRookAMoved, blackRookHMoved
            )
        )

        if (m.isEnPassant) {
            squares[m.capturedSquare] = EMPTY
        }

        squares[m.to] = if (m.promotion != EMPTY) color * m.promotion else movingPiece
        squares[m.from] = EMPTY

        if (m.isCastleKingSide) {
            val homeRow = m.from / 8
            squares[homeRow * 8 + 5] = squares[homeRow * 8 + 7]
            squares[homeRow * 8 + 7] = EMPTY
        } else if (m.isCastleQueenSide) {
            val homeRow = m.from / 8
            squares[homeRow * 8 + 3] = squares[homeRow * 8 + 0]
            squares[homeRow * 8 + 0] = EMPTY
        }

        // оновлення прав рокіровки
        val type = Math.abs(movingPiece)
        if (type == KING) {
            if (color == WHITE) whiteKingMoved = true else blackKingMoved = true
        }
        if (type == ROOK) {
            if (color == WHITE) {
                if (m.from == 7 * 8 + 0) whiteRookAMoved = true
                if (m.from == 7 * 8 + 7) whiteRookHMoved = true
            } else {
                if (m.from == 0 * 8 + 0) blackRookAMoved = true
                if (m.from == 0 * 8 + 7) blackRookHMoved = true
            }
        }
        // якщо з'їли туру на початковій клітинці — теж втрачаємо право рокіровки
        if (m.to == 7 * 8 + 0) whiteRookAMoved = true
        if (m.to == 7 * 8 + 7) whiteRookHMoved = true
        if (m.to == 0 * 8 + 0) blackRookAMoved = true
        if (m.to == 0 * 8 + 7) blackRookHMoved = true

        enPassantTarget = if (type == PAWN && Math.abs(m.to / 8 - m.from / 8) == 2) {
            (m.to / 8 + m.from / 8) / 2 * 8 + m.from % 8
        } else -1

        halfMoveClock = if (type == PAWN || m.capturedPiece != EMPTY) 0 else halfMoveClock + 1
        sideToMove = -sideToMove
    }

    fun unmakeMove() {
        val entry = history.removeLast()
        val m = entry.move
        sideToMove = -sideToMove
        val color = sideToMove
        val movedPiece = if (m.promotion != EMPTY) color * PAWN else squares[m.to]

        squares[m.from] = movedPiece
        squares[m.to] = EMPTY

        if (m.isEnPassant) {
            squares[m.capturedSquare] = m.capturedPiece
        } else if (m.capturedPiece != EMPTY) {
            squares[m.to] = m.capturedPiece
        }

        if (m.isCastleKingSide) {
            val homeRow = m.from / 8
            squares[homeRow * 8 + 7] = squares[homeRow * 8 + 5]
            squares[homeRow * 8 + 5] = EMPTY
        } else if (m.isCastleQueenSide) {
            val homeRow = m.from / 8
            squares[homeRow * 8 + 0] = squares[homeRow * 8 + 3]
            squares[homeRow * 8 + 3] = EMPTY
        }

        enPassantTarget = entry.prevEnPassant
        halfMoveClock = entry.prevHalfMove
        whiteKingMoved = entry.prevWK; whiteRookAMoved = entry.prevWRA; whiteRookHMoved = entry.prevWRH
        blackKingMoved = entry.prevBK; blackRookAMoved = entry.prevBRA; blackRookHMoved = entry.prevBRH
    }

    fun isCheckmate(color: Int): Boolean = isInCheck(color) && legalMoves(color).isEmpty()
    fun isStalemate(color: Int): Boolean = !isInCheck(color) && legalMoves(color).isEmpty()
    fun isDraw(): Boolean = halfMoveClock >= 100 // 50 ходів без взяття/пішака (спрощено)
}
