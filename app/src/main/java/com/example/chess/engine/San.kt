package com.example.chess.engine

/**
 * Генерація шахової алгебраїчної нотації (SAN) для запису партії у форматі PGN.
 * baseSan() треба викликати ДО того, як хід застосований до дошки (board.makeMove) —
 * бо для розрізнення однакових фігур (напр. дві тури) і визначення взяття потрібен
 * стан дошки "до ходу". checkSuffix() навпаки викликається ПІСЛЯ ходу.
 */
object San {

    fun fileOf(sq: Int): Char = 'a' + (sq % 8)
    fun rankOf(sq: Int): Char = '8' - (sq / 8)
    fun squareName(sq: Int): String = "${fileOf(sq)}${rankOf(sq)}"

    private fun pieceLetter(type: Int): String = when (type) {
        KNIGHT -> "N"; BISHOP -> "B"; ROOK -> "R"; QUEEN -> "Q"; KING -> "K"; else -> ""
    }

    /** Викликати ПЕРЕД board.makeMove(move). */
    fun baseSan(board: Board, move: Move): String {
        if (move.isCastleKingSide) return "O-O"
        if (move.isCastleQueenSide) return "O-O-O"

        val movingPiece = board.squares[move.from]
        val type = Math.abs(movingPiece)
        val color = if (movingPiece > 0) WHITE else BLACK
        val isCapture = move.capturedPiece != EMPTY || move.isEnPassant
        val destName = squareName(move.to)

        if (type == PAWN) {
            val sb = StringBuilder()
            if (isCapture) {
                sb.append(fileOf(move.from))
                sb.append('x')
            }
            sb.append(destName)
            if (move.promotion != EMPTY) {
                sb.append('=').append(pieceLetter(move.promotion))
            }
            return sb.toString()
        }

        // диференціація: чи є інші свої фігури того ж типу, що теж можуть піти на move.to
        val others = board.legalMoves(color).filter {
            it.to == move.to && it.from != move.from && Math.abs(board.squares[it.from]) == type
        }
        var disambiguation = ""
        if (others.isNotEmpty()) {
            val sameFile = others.any { it.from % 8 == move.from % 8 }
            val sameRank = others.any { it.from / 8 == move.from / 8 }
            disambiguation = when {
                !sameFile -> fileOf(move.from).toString()
                !sameRank -> rankOf(move.from).toString()
                else -> squareName(move.from)
            }
        }

        val sb = StringBuilder()
        sb.append(pieceLetter(type))
        sb.append(disambiguation)
        if (isCapture) sb.append('x')
        sb.append(destName)
        return sb.toString()
    }

    /** Викликати ПІСЛЯ board.makeMove(move); sideToMoveAfter = board.sideToMove після ходу. */
    fun checkSuffix(boardAfterMove: Board, sideToMoveAfter: Int): String = when {
        boardAfterMove.isCheckmate(sideToMoveAfter) -> "#"
        boardAfterMove.isInCheck(sideToMoveAfter) -> "+"
        else -> ""
    }
}
