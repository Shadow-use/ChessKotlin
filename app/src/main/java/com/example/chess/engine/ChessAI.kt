package com.example.chess.engine

import kotlin.random.Random

enum class Difficulty(val depth: Int, val randomness: Int) {
    EASY(1, 40),    // невелика глибина + багато випадковості серед непоганих ходів
    MEDIUM(2, 15),
    HARD(3, 0)
}

/**
 * Простий, але не наївний рушій оцінки + мінімакс з альфа-бета відсіканням.
 * HARD (глибина 3 напівходи AI = 3-ply search) достатньо сильний для гри проти
 * людини-любителя; EASY навмисно послаблений через мілкий пошук і випадковість.
 */
class ChessAI(private val difficulty: Difficulty) {

    private val pieceValue = mapOf(
        PAWN to 100, KNIGHT to 320, BISHOP to 330, ROOK to 500, QUEEN to 900, KING to 20000
    )

    // Спрощені піщо-позиційні таблиці (з погляду білих; для чорних дзеркалимо по рядках)
    private val pawnTable = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        50, 50, 50, 50, 50, 50, 50, 50,
        10, 10, 20, 30, 30, 20, 10, 10,
        5, 5, 10, 25, 25, 10, 5, 5,
        0, 0, 0, 20, 20, 0, 0, 0,
        5, -5, -10, 0, 0, -10, -5, 5,
        5, 10, 10, -20, -20, 10, 10, 5,
        0, 0, 0, 0, 0, 0, 0, 0
    )
    private val knightTable = intArrayOf(
        -50, -40, -30, -30, -30, -30, -40, -50,
        -40, -20, 0, 0, 0, 0, -20, -40,
        -30, 0, 10, 15, 15, 10, 0, -30,
        -30, 5, 15, 20, 20, 15, 5, -30,
        -30, 0, 15, 20, 20, 15, 0, -30,
        -30, 5, 10, 15, 15, 10, 5, -30,
        -40, -20, 0, 5, 5, 0, -20, -40,
        -50, -40, -30, -30, -30, -30, -40, -50
    )
    private val bishopTable = intArrayOf(
        -20, -10, -10, -10, -10, -10, -10, -20,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -10, 0, 10, 10, 10, 10, 0, -10,
        -10, 5, 5, 10, 10, 5, 5, -10,
        -10, 0, 10, 10, 10, 10, 0, -10,
        -10, 10, 10, 10, 10, 10, 10, -10,
        -10, 5, 0, 0, 0, 0, 5, -10,
        -20, -10, -10, -10, -10, -10, -10, -20
    )
    private val rookTable = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        5, 10, 10, 10, 10, 10, 10, 5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        0, 0, 0, 5, 5, 0, 0, 0
    )
    private val queenTable = intArrayOf(
        -20, -10, -10, -5, -5, -10, -10, -20,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -10, 0, 5, 5, 5, 5, 0, -10,
        -5, 0, 5, 5, 5, 5, 0, -5,
        0, 0, 5, 5, 5, 5, 0, -5,
        -10, 5, 5, 5, 5, 5, 0, -10,
        -10, 0, 5, 0, 0, 0, 0, -10,
        -20, -10, -10, -5, -5, -10, -10, -20
    )
    private val kingTable = intArrayOf(
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -20, -30, -30, -40, -40, -30, -30, -20,
        -10, -20, -20, -20, -20, -20, -20, -10,
        20, 20, 0, 0, 0, 0, 20, 20,
        20, 30, 10, 0, 0, 10, 30, 20
    )

    private fun pst(type: Int, sq: Int, color: Int): Int {
        val row = sq / 8; val col = sq % 8
        val idx = if (color == WHITE) row * 8 + col else (7 - row) * 8 + col
        return when (type) {
            PAWN -> pawnTable[idx]
            KNIGHT -> knightTable[idx]
            BISHOP -> bishopTable[idx]
            ROOK -> rookTable[idx]
            QUEEN -> queenTable[idx]
            KING -> kingTable[idx]
            else -> 0
        }
    }

    private fun evaluate(board: Board): Int {
        var score = 0
        for (sq in 0 until 64) {
            val piece = board.squares[sq]
            if (piece == 0) continue
            val color = if (piece > 0) WHITE else BLACK
            val type = Math.abs(piece)
            val value = (pieceValue[type] ?: 0) + pst(type, sq, color)
            score += if (color == WHITE) value else -value
        }
        return score
    }

    /** Повертає найкращий хід для сторони board.sideToMove. */
    fun findBestMove(board: Board): Move? {
        val color = board.sideToMove
        val moves = board.legalMoves(color)
        if (moves.isEmpty()) return null

        // невелика випадковість для EASY/MEDIUM: оцінюємо всі ходи, потім
        // випадково обираємо серед тих, що відстають від найкращого не більше ніж randomness centipawns
        data class Scored(val move: Move, val score: Int)
        val scored = ArrayList<Scored>()

        for (m in moves) {
            board.makeMove(m)
            val value = -negamax(board, difficulty.depth - 1, -1_000_000, 1_000_000, -color)
            board.unmakeMove()
            scored.add(Scored(m, value))
        }

        scored.sortByDescending { it.score }
        val best = scored.first().score
        val candidates = scored.filter { best - it.score <= difficulty.randomness }
        return candidates[Random.nextInt(candidates.size)].move
    }

    /** Negamax з альфа-бета відсіканням. Повертає оцінку з погляду сторони color. */
    private fun negamax(board: Board, depth: Int, alphaIn: Int, betaIn: Int, color: Int): Int {
        var alpha = alphaIn
        val beta = betaIn
        if (depth == 0) {
            return color * evaluate(board)
        }
        val moves = board.legalMoves(color).toMutableList()
        if (moves.isEmpty()) {
            return if (board.isInCheck(color)) -100000 - depth else 0
        }
        // проста евристика впорядкування: спочатку взяття
        moves.sortByDescending { it.capturedPiece != EMPTY }

        var value = -1_000_000
        for (m in moves) {
            board.makeMove(m)
            val score = -negamax(board, depth - 1, -beta, -alpha, -color)
            board.unmakeMove()
            if (score > value) value = score
            if (value > alpha) alpha = value
            if (alpha >= beta) break
        }
        return value
    }
}
