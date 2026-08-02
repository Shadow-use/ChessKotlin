package com.example.chess

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.example.chess.engine.*
import com.example.chess.ui.ChessView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), ChessView.Listener {

    private lateinit var chessView: ChessView
    private lateinit var statusText: TextView
    private lateinit var movesText: TextView
    private lateinit var movesScroll: ScrollView
    private lateinit var difficultySpinner: Spinner
    private val mainHandler = Handler(Looper.getMainLooper())

    private var difficulty = Difficulty.MEDIUM
    private var difficultyLabel = "Середній"
    private var aiThinking = false

    /** Список ходів партії у нотації SAN, у порядку виконання (білі, чорні, білі, чорні...). */
    private val sanMoves = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        chessView = findViewById(R.id.chessView)
        statusText = findViewById(R.id.statusText)
        movesText = findViewById(R.id.movesText)
        movesScroll = findViewById(R.id.movesScroll)
        difficultySpinner = findViewById(R.id.difficultySpinner)

        val labels = listOf("Легкий", "Середній", "Важкий")
        difficultySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        difficultySpinner.setSelection(1)
        difficultySpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                difficultyLabel = labels[position]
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
        findViewById<Button>(R.id.saveButton).setOnClickListener { saveGame() }

        startNewGame()
    }

    // ---------- Вибір складності ----------
    // Складність обирається у випадаючому списку (Spinner) вгорі екрана:
    // "Легкий" / "Середній" / "Важкий". Вибір діє одразу з наступного ходу AI,
    // можна міняти й посеред партії.

    private fun startNewGame() {
        chessView.board = Board().apply { setupInitial() }
        chessView.interactionEnabled = true
        chessView.lastMove = null
        sanMoves.clear()
        chessView.refresh()
        updateMovesText()
        updateStatus()
    }

    private fun undoLastRound() {
        if (aiThinking) return
        val board = chessView.board
        val originalSize = board.history.size
        val toRemove = when {
            originalSize >= 2 -> 2
            originalSize == 1 -> 1
            else -> 0
        }
        repeat(toRemove) { board.unmakeMove() }
        repeat(toRemove) { if (sanMoves.isNotEmpty()) sanMoves.removeAt(sanMoves.size - 1) }

        chessView.lastMove = board.history.lastOrNull()?.move
        chessView.interactionEnabled = true
        chessView.refresh()
        updateMovesText()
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

    override fun onHumanMoveMade(move: Move, san: String) {
        sanMoves.add(san)
        updateMovesText()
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
                    val baseSan = San.baseSan(board, move)
                    board.makeMove(move)
                    val suffix = San.checkSuffix(board, board.sideToMove)
                    sanMoves.add(baseSan + suffix)
                    chessView.lastMove = move
                    chessView.refresh()
                    updateMovesText()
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

    // ---------- Запис ходів / PGN ----------

    private fun updateMovesText() {
        val sb = StringBuilder()
        for (i in sanMoves.indices step 2) {
            val moveNumber = i / 2 + 1
            sb.append("$moveNumber. ${sanMoves[i]} ")
            if (i + 1 < sanMoves.size) sb.append("${sanMoves[i + 1]}   ")
        }
        movesText.text = sb.toString()
        movesScroll.post { movesScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun currentResultTag(board: Board): String {
        val turn = board.sideToMove
        return when {
            board.isCheckmate(turn) -> if (turn == WHITE) "0-1" else "1-0"
            board.isStalemate(turn) || board.isDraw() -> "1/2-1/2"
            else -> "*"
        }
    }

    private fun buildPgn(): String {
        val board = chessView.board
        val date = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val result = currentResultTag(board)

        val sb = StringBuilder()
        sb.append("[Event \"Гра проти комп'ютера\"]\n")
        sb.append("[Site \"ChessKotlin Android\"]\n")
        sb.append("[Date \"$date\"]\n")
        sb.append("[Round \"-\"]\n")
        sb.append("[White \"Гравець\"]\n")
        sb.append("[Black \"Комп'ютер ($difficultyLabel)\"]\n")
        sb.append("[Result \"$result\"]\n\n")

        for (i in sanMoves.indices step 2) {
            val moveNumber = i / 2 + 1
            sb.append("$moveNumber. ${sanMoves[i]} ")
            if (i + 1 < sanMoves.size) sb.append("${sanMoves[i + 1]} ")
        }
        sb.append(result)
        return sb.toString()
    }

    private fun saveGame() {
        if (sanMoves.isEmpty()) {
            Toast.makeText(this, "Партія ще не почалась — нема що зберігати.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val pgn = buildPgn()
            val dir = File(getExternalFilesDir(null), "partii")
            if (!dir.exists()) dir.mkdirs()
            val filename = "game_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".pgn"
            val file = File(dir, filename)
            file.writeText(pgn)

            Toast.makeText(this, "Збережено: ${file.absolutePath}", Toast.LENGTH_LONG).show()

            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Поділитися партією (PGN)"))
        } catch (e: Exception) {
            Toast.makeText(this, "Не вдалось зберегти: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
