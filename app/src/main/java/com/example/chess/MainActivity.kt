package com.example.chess

import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.chess.engine.*
import com.example.chess.ui.ChessView
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), ChessView.Listener {

    private lateinit var chessView: ChessView
    private lateinit var statusText: TextView
    private lateinit var difficultySpinner: Spinner
    private val mainHandler = Handler(Looper.getMainLooper())

    private var difficulty = Difficulty.MEDIUM
    private var aiThinking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        chessView = findViewById(R.id.chessView)
        statusText = findViewById(R.id.statusText)
        difficultySpinner = findViewById(R.id.difficultySpinner)

        val labels = listOf("Легкий", "Середній", "Важкий")
        difficultySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        difficultySpinner.setSelection(1)
        difficultySpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                difficulty = when (position) {
                    0 -> Difficulty.EASY
                    2 -> Difficulty.HARD
                    else -> Difficulty.MEDIUM
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        chessView.listener = this
        chessView.humanColor = WHITE

        findViewById<Button>(R.id.newGameButton).setOnClickListener { startNewGame() }
        findViewById<Button>(R.id.undoButton).setOnClickListener { undoLastRound() }

        startNewGame()
    }

    private fun startNewGame() {
        chessView.board = Board().apply { setupInitial() }
        chessView.interactionEnabled = true
        chessView.refresh()
        updateStatus()
    }

    private fun undoLastRound() {
        if (aiThinking) return
        val board = chessView.board
        // прибираємо хід AI та хід гравця (два напівходи), якщо вони є
        if (board.history.size >= 2) {
            board.unmakeMove()
            board.unmakeMove()
        } else if (board.history.size == 1) {
            board.unmakeMove()
        }
        chessView.interactionEnabled = true
        chessView.refresh()
        updateStatus()
    }

    override fun onPromotionNeeded(color: Int, onChosen: (Int) -> Unit) {
        val options = arrayOf("Ферзь", "Тура", "Слон", "Кінь")
        val types = intArrayOf(QUEEN, ROOK, BISHOP, KNIGHT)
        AlertDialog.Builder(this)
            .setTitle("Оберіть фігуру")
            .setItems(options) { dialog, which ->
                onChosen(types[which])
                dialog.dismiss()
            }
            .setCancelable(false)
            .show()
    }

    override fun onHumanMoveMade() {
        updateStatus()
        val board = chessView.board
        if (isGameOver(board)) return
        if (board.sideToMove != chessView.humanColor) {
            runAiTurn()
        }
    }

    private fun runAiTurn() {
        aiThinking = true
        chessView.interactionEnabled = false
        statusText.text = "Комп'ютер думає…"
        val board = chessView.board
        val searchBoard = board.copy()
        val ai = ChessAI(difficulty)
        thread {
            val move = ai.findBestMove(searchBoard)
            mainHandler.post {
                if (move != null) {
                    board.makeMove(move)
                    chessView.refresh()
                }
                aiThinking = false
                chessView.interactionEnabled = true
                updateStatus()
            }
        }
    }

    private fun isGameOver(board: Board): Boolean {
        return board.isCheckmate(board.sideToMove) || board.isStalemate(board.sideToMove) || board.isDraw()
    }

    private fun updateStatus() {
        val board = chessView.board
        val turn = board.sideToMove
        val turnName = if (turn == WHITE) "білих" else "чорних"

        statusText.text = when {
            board.isCheckmate(turn) -> {
                chessView.interactionEnabled = false
                val winner = if (turn == WHITE) "Чорні" else "Білі"
                "Мат! $winner перемагають."
            }
            board.isStalemate(turn) -> {
                chessView.interactionEnabled = false
                "Пат. Нічия."
            }
            board.isDraw() -> {
                chessView.interactionEnabled = false
                "Нічия (50 ходів без взяття)."
            }
            board.isInCheck(turn) -> "Шах! Хід $turnName."
            else -> "Хід $turnName."
        }
    }
}
