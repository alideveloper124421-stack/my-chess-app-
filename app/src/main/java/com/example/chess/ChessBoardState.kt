package com.example.chess

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.example.R
import kotlin.math.abs

enum class PieceColor {
    WHITE, BLACK;

    fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE
    fun displayName(): String = if (this == WHITE) "White" else "Black"
}

enum class PieceType(val symbol: String) {
    PAWN(""),
    KNIGHT("N"),
    BISHOP("B"),
    ROOK("R"),
    QUEEN("Q"),
    KING("K")
}

data class Piece(
    val type: PieceType,
    val color: PieceColor
) {
    @DrawableRes
    fun drawableRes(): Int = when (color) {
        PieceColor.WHITE -> when (type) {
            PieceType.KING -> R.drawable.piece_white_king
            PieceType.QUEEN -> R.drawable.piece_white_queen
            PieceType.ROOK -> R.drawable.piece_white_rook
            PieceType.BISHOP -> R.drawable.piece_white_bishop
            PieceType.KNIGHT -> R.drawable.piece_white_knight
            PieceType.PAWN -> R.drawable.piece_white_pawn
        }
        PieceColor.BLACK -> when (type) {
            PieceType.KING -> R.drawable.piece_black_king
            PieceType.QUEEN -> R.drawable.piece_black_queen
            PieceType.ROOK -> R.drawable.piece_black_rook
            PieceType.BISHOP -> R.drawable.piece_black_bishop
            PieceType.KNIGHT -> R.drawable.piece_black_knight
            PieceType.PAWN -> R.drawable.piece_black_pawn
        }
    }
}

@JvmInline
value class Square(val index: Int) {
    val file: Int get() = index and 7
    val rank: Int get() = index ushr 3

    fun algebraic(): String = "${('a' + file)}${rank + 1}"

    companion object {
        fun of(file: Int, rank: Int): Square = Square((rank shl 3) or file)
        fun fromAlgebraic(str: String): Square? {
            if (str.length < 2) return null
            val f = str[0] - 'a'
            val r = str[1] - '1'
            return if (f in 0..7 && r in 0..7) of(f, r) else null
        }
    }
}

data class ChessMove(
    val from: Square,
    val to: Square,
    val promotion: PieceType? = null,
    val isCastleKingSide: Boolean = false,
    val isCastleQueenSide: Boolean = false,
    val isEnPassant: Boolean = false,
    val isCapture: Boolean = false
) {
    fun toUci(): String {
        val promo = when (promotion) {
            PieceType.QUEEN -> "q"
            PieceType.ROOK -> "r"
            PieceType.BISHOP -> "b"
            PieceType.KNIGHT -> "n"
            else -> ""
        }
        return "${from.algebraic()}${to.algebraic()}$promo"
    }
}

enum class MoveQuality(
    val label: String,
    @DrawableRes val iconRes: Int,
    val color: Color
) {
    BOOK("Book", R.drawable.ui_ic_book, Color(0xFFC084FC)),
    BEST("Best", R.drawable.ui_ic_best, Color(0xFF22C55E)),
    GOOD("Good", R.drawable.ui_ic_good, Color(0xFF38BDF8)),
    MISTAKE("Mistake", R.drawable.ui_ic_mistake, Color(0xFFF59E0B)),
    BAD("Blunder", R.drawable.ui_ic_bad, Color(0xFFEF4444))
}

data class MoveHistoryEntry(
    val move: ChessMove,
    val san: String,
    val uci: String,
    val mover: PieceColor,
    val ply: Int,
    val isStockfishMove: Boolean,
    val quality: MoveQuality? = null,
    val stockfishEvalCp: Int? = null,
    val stockfishMateIn: Int? = null,
    val snapshotAfter: BoardSnapshot
)

data class CastlingRights(
    val whiteKingSide: Boolean = true,
    val whiteQueenSide: Boolean = true,
    val blackKingSide: Boolean = true,
    val blackQueenSide: Boolean = true
) {
    fun toFen(): String {
        val sb = StringBuilder()
        if (whiteKingSide) sb.append('K')
        if (whiteQueenSide) sb.append('Q')
        if (blackKingSide) sb.append('k')
        if (blackQueenSide) sb.append('q')
        return if (sb.isEmpty()) "-" else sb.toString()
    }
}

sealed interface GameStatus {
    data object Ongoing : GameStatus
    data class Check(val sideInCheck: PieceColor) : GameStatus
    data class Checkmate(val winner: PieceColor) : GameStatus
    data object Stalemate : GameStatus
    data class Draw(val reason: String) : GameStatus

    val isGameOver: Boolean
        get() = this is Checkmate || this is Stalemate || this is Draw
}

data class BoardSnapshot(
    val board: List<Piece?>,
    val turn: PieceColor,
    val castlingRights: CastlingRights,
    val enPassantTarget: Square?,
    val halfMoveClock: Int,
    val fullMoveNumber: Int,
    val status: GameStatus,
    val positionCounts: Map<String, Int>
) {
    fun toFen(): String {
        val placement = StringBuilder(72)
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val p = board[Square.of(file, rank).index]
                if (p == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        placement.append(empty)
                        empty = 0
                    }
                    val ch = when (p.type) {
                        PieceType.PAWN -> 'p'
                        PieceType.KNIGHT -> 'n'
                        PieceType.BISHOP -> 'b'
                        PieceType.ROOK -> 'r'
                        PieceType.QUEEN -> 'q'
                        PieceType.KING -> 'k'
                    }
                    placement.append(if (p.color == PieceColor.WHITE) ch.uppercaseChar() else ch)
                }
            }
            if (empty > 0) placement.append(empty)
            if (rank > 0) placement.append('/')
        }
        val side = if (turn == PieceColor.WHITE) "w" else "b"
        val ep = enPassantTarget?.algebraic() ?: "-"
        return "$placement $side ${castlingRights.toFen()} $ep $halfMoveClock $fullMoveNumber"
    }
}

enum class EngineThinkMode(
    val label: String,
    val uciGoCommand: String,
    val badgeText: String
) {
    FAST_500MS("Fast (500ms)", "go movetime 500", "500ms"),
    BALANCED_1500MS("Balanced (1.5s)", "go movetime 1500", "1.5s"),
    DEEP_3000MS("Deep (3.0s)", "go movetime 3000", "3.0s"),
    DEPTH_12("Depth 12", "go depth 12", "D12"),
    DEPTH_16("Depth 16", "go depth 16", "D16")
}

enum class BoardTheme(
    val id: String,
    val displayName: String,
    val lightSquare: Color,
    val darkSquare: Color,
    val borderColor: Color,
    val coordColor: Color,
    @DrawableRes val previewRes: Int,
    val isBeveled3d: Boolean,
    val usesBoard800Texture: Boolean = false
) {
    // Primary 3D-look beveled themes (tm2_*)
    BEVEL_CLASSIC(
        id = "tm2_classic",
        displayName = "Classic 3D",
        lightSquare = Color(0xFFF9D297),
        darkSquare = Color(0xFF734E34),
        borderColor = Color(0xFFE5B887),
        coordColor = Color(0xFF2B180C),
        previewRes = R.drawable.board_tm2_classic_large,
        isBeveled3d = true
    ),
    BEVEL_WOOD(
        id = "tm2_wood",
        displayName = "Walnut 3D",
        lightSquare = Color(0xFFF7F6F2),
        darkSquare = Color(0xFF2D1F14),
        borderColor = Color(0xFFE6DFD5),
        coordColor = Color(0xFF2A190E),
        previewRes = R.drawable.board_tm2_wood_large,
        isBeveled3d = true
    ),
    BEVEL_GREEN(
        id = "tm2_green",
        displayName = "Tournament 3D",
        lightSquare = Color(0xFFF7EDE4),
        darkSquare = Color(0xFF00633D),
        borderColor = Color(0xFF06472C),
        coordColor = Color(0xFFF7EDE4),
        previewRes = R.drawable.board_tm2_green_large,
        isBeveled3d = true
    ),
    BEVEL_GOLD(
        id = "tm2_gold",
        displayName = "Gold 3D",
        lightSquare = Color(0xFFEDC683),
        darkSquare = Color(0xFF6F3F01),
        borderColor = Color(0xFF593100),
        coordColor = Color(0xFFFAE6C5),
        previewRes = R.drawable.board_tm2_gold_large,
        isBeveled3d = true
    ),
    BEVEL_DARK(
        id = "tm2_dark",
        displayName = "Dark 3D",
        lightSquare = Color(0xFFD5B87C),
        darkSquare = Color(0xFF1A1A1A),
        borderColor = Color(0xFF121214),
        coordColor = Color(0xFFD5B87C),
        previewRes = R.drawable.board_tm2_dark_large,
        isBeveled3d = true
    ),
    BEVEL_LIGHT(
        id = "tm2_light",
        displayName = "Light Oak 3D",
        lightSquare = Color(0xFFEDC69D),
        darkSquare = Color(0xFF6C4325),
        borderColor = Color(0xFFD7AE82),
        coordColor = Color(0xFF2B180C),
        previewRes = R.drawable.board_tm2_light_large,
        isBeveled3d = true
    ),
    BEVEL_GRAY(
        id = "tm2_gray",
        displayName = "Gray Ash 3D",
        lightSquare = Color(0xFFF1DAB1),
        darkSquare = Color(0xFF6B4226),
        borderColor = Color(0xFFCBB18B),
        coordColor = Color(0xFF2B180C),
        previewRes = R.drawable.board_tm2_gray_large,
        isBeveled3d = true
    ),
    BEVEL_BLACK(
        id = "tm2_black",
        displayName = "Midnight 3D",
        lightSquare = Color(0xFFF8D78A),
        darkSquare = Color(0xFF171111),
        borderColor = Color(0xFFE3B785),
        coordColor = Color(0xFF171111),
        previewRes = R.drawable.board_tm2_black_large,
        isBeveled3d = true
    ),

    // Default board800x800 wood grain + flat classic themes (tm_*)
    BOARD_800(
        id = "board800",
        displayName = "Board 800 Wood",
        lightSquare = Color(0xFFF9D297),
        darkSquare = Color(0xFF734E34),
        borderColor = Color(0xFFE5B887),
        coordColor = Color(0xFF2B180C),
        previewRes = R.drawable.board_800x800,
        isBeveled3d = false,
        usesBoard800Texture = true
    ),
    FLAT_CLASSIC(
        id = "tm_classic",
        displayName = "Classic Flat",
        lightSquare = Color(0xFFF9D297),
        darkSquare = Color(0xFF734E34),
        borderColor = Color(0xFFE5B887),
        coordColor = Color(0xFF2B180C),
        previewRes = R.drawable.board_tm_classic_large,
        isBeveled3d = false
    ),
    FLAT_WOOD(
        id = "tm_wood",
        displayName = "Walnut Flat",
        lightSquare = Color(0xFFF7F6F2),
        darkSquare = Color(0xFF2D1F14),
        borderColor = Color(0xFFE6DFD5),
        coordColor = Color(0xFF2A190E),
        previewRes = R.drawable.board_tm_wood_large,
        isBeveled3d = false
    ),
    FLAT_GREEN(
        id = "tm_green",
        displayName = "Green Flat",
        lightSquare = Color(0xFFF7EDE4),
        darkSquare = Color(0xFF00633D),
        borderColor = Color(0xFF06472C),
        coordColor = Color(0xFFF7EDE4),
        previewRes = R.drawable.board_tm_green_large,
        isBeveled3d = false
    ),
    FLAT_GOLD(
        id = "tm_gold",
        displayName = "Gold Flat",
        lightSquare = Color(0xFFEDC683),
        darkSquare = Color(0xFF6F3F01),
        borderColor = Color(0xFF593100),
        coordColor = Color(0xFFFAE6C5),
        previewRes = R.drawable.board_tm_gold_large,
        isBeveled3d = false
    ),
    FLAT_DARK(
        id = "tm_dark",
        displayName = "Dark Flat",
        lightSquare = Color(0xFFD5B87C),
        darkSquare = Color(0xFF1A1A1A),
        borderColor = Color(0xFF121214),
        coordColor = Color(0xFFD5B87C),
        previewRes = R.drawable.board_tm_dark_large,
        isBeveled3d = false
    ),
    FLAT_LIGHT(
        id = "tm_light",
        displayName = "Light Flat",
        lightSquare = Color(0xFFEDC69D),
        darkSquare = Color(0xFF6C4325),
        borderColor = Color(0xFFD7AE82),
        coordColor = Color(0xFF2B180C),
        previewRes = R.drawable.board_tm_light_large,
        isBeveled3d = false
    ),
    FLAT_GRAY(
        id = "tm_gray",
        displayName = "Gray Flat",
        lightSquare = Color(0xFFF1DAB1),
        darkSquare = Color(0xFF6B4226),
        borderColor = Color(0xFFCBB18B),
        coordColor = Color(0xFF2B180C),
        previewRes = R.drawable.board_tm_gray_large,
        isBeveled3d = false
    ),
    FLAT_BLACK(
        id = "tm_black",
        displayName = "Black Flat",
        lightSquare = Color(0xFFF8D78A),
        darkSquare = Color(0xFF171111),
        borderColor = Color(0xFFE3B785),
        coordColor = Color(0xFF171111),
        previewRes = R.drawable.board_tm_black_large,
        isBeveled3d = false
    );

    companion object {
        fun fromId(id: String): BoardTheme = entries.firstOrNull { it.id == id } ?: BEVEL_CLASSIC
    }
}

/**
 * Lightweight legal-move validator and FEN generator for Stockfish 18 UCI integration.
 * Contains zero AI search, minimax, or heuristic evaluation.
 */
object ChessBoardRules {

    private val KNIGHT_OFFSETS = arrayOf(
        1 to 2, 2 to 1, 2 to -1, 1 to -2,
        -1 to -2, -2 to -1, -2 to 1, -1 to 2
    )
    private val BISHOP_DIRS = arrayOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
    private val ROOK_DIRS = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    private val QUEEN_DIRS = BISHOP_DIRS + ROOK_DIRS
    private val PROMOTION_TYPES = listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)

    fun initialSnapshot(): BoardSnapshot {
        val board = MutableList<Piece?>(64) { null }
        val backRank = listOf(
            PieceType.ROOK, PieceType.KNIGHT, PieceType.BISHOP, PieceType.QUEEN,
            PieceType.KING, PieceType.BISHOP, PieceType.KNIGHT, PieceType.ROOK
        )
        for (file in 0..7) {
            board[Square.of(file, 0).index] = Piece(backRank[file], PieceColor.WHITE)
            board[Square.of(file, 1).index] = Piece(PieceType.PAWN, PieceColor.WHITE)
            board[Square.of(file, 6).index] = Piece(PieceType.PAWN, PieceColor.BLACK)
            board[Square.of(file, 7).index] = Piece(backRank[file], PieceColor.BLACK)
        }
        val castling = CastlingRights()
        val key = repetitionKey(board, PieceColor.WHITE, castling, null)
        return BoardSnapshot(
            board = board,
            turn = PieceColor.WHITE,
            castlingRights = castling,
            enPassantTarget = null,
            halfMoveClock = 0,
            fullMoveNumber = 1,
            status = GameStatus.Ongoing,
            positionCounts = mapOf(key to 1)
        )
    }

    fun legalMoves(snapshot: BoardSnapshot): List<ChessMove> {
        if (snapshot.status.isGameOver) return emptyList()
        return legalMovesForBoard(snapshot.board, snapshot.turn, snapshot.castlingRights, snapshot.enPassantTarget)
    }

    fun legalMovesFrom(snapshot: BoardSnapshot, square: Square): List<ChessMove> {
        if (snapshot.status.isGameOver) return emptyList()
        val piece = snapshot.board[square.index] ?: return emptyList()
        if (piece.color != snapshot.turn) return emptyList()
        return legalMoves(snapshot).filter { it.from == square }
    }

    fun findLegalMoveFromUci(snapshot: BoardSnapshot, uciMove: String): ChessMove? {
        val clean = uciMove.trim().lowercase()
        if (clean.length < 4) return null
        val from = Square.fromAlgebraic(clean.substring(0, 2)) ?: return null
        val to = Square.fromAlgebraic(clean.substring(2, 4)) ?: return null
        val promo = when (clean.getOrNull(4)) {
            'q' -> PieceType.QUEEN
            'r' -> PieceType.ROOK
            'b' -> PieceType.BISHOP
            'n' -> PieceType.KNIGHT
            else -> null
        }
        return legalMoves(snapshot).firstOrNull {
            it.from == from && it.to == to && it.promotion == promo
        }
    }

    private fun legalMovesForBoard(
        board: List<Piece?>,
        turn: PieceColor,
        castlingRights: CastlingRights,
        enPassantTarget: Square?
    ): List<ChessMove> {
        val pseudo = mutableListOf<ChessMove>()
        for (idx in 0..63) {
            val piece = board[idx] ?: continue
            if (piece.color != turn) continue
            val sq = Square(idx)
            when (piece.type) {
                PieceType.PAWN -> addPawnMoves(board, sq, turn, enPassantTarget, pseudo)
                PieceType.KNIGHT -> addJumpMoves(board, sq, turn, KNIGHT_OFFSETS, pseudo)
                PieceType.BISHOP -> addSlidingMoves(board, sq, turn, BISHOP_DIRS, pseudo)
                PieceType.ROOK -> addSlidingMoves(board, sq, turn, ROOK_DIRS, pseudo)
                PieceType.QUEEN -> addSlidingMoves(board, sq, turn, QUEEN_DIRS, pseudo)
                PieceType.KING -> {
                    addJumpMoves(board, sq, turn, QUEEN_DIRS, pseudo)
                    addCastlingMoves(board, turn, castlingRights, pseudo)
                }
            }
        }
        val scratch = board.toMutableList()
        return pseudo.filter { isMoveLegal(scratch, it, turn) }
    }

    private fun addPawnMoves(
        board: List<Piece?>,
        from: Square,
        color: PieceColor,
        epTarget: Square?,
        out: MutableList<ChessMove>
    ) {
        val dir = if (color == PieceColor.WHITE) 1 else -1
        val startRank = if (color == PieceColor.WHITE) 1 else 6
        val promoRank = if (color == PieceColor.WHITE) 7 else 0
        val nextRank = from.rank + dir
        if (nextRank !in 0..7) return

        val oneStep = Square.of(from.file, nextRank)
        if (board[oneStep.index] == null) {
            if (nextRank == promoRank) {
                PROMOTION_TYPES.forEach { out.add(ChessMove(from, oneStep, promotion = it)) }
            } else {
                out.add(ChessMove(from, oneStep))
                if (from.rank == startRank) {
                    val twoStep = Square.of(from.file, from.rank + 2 * dir)
                    if (board[twoStep.index] == null) {
                        out.add(ChessMove(from, twoStep))
                    }
                }
            }
        }

        for (df in arrayOf(-1, 1)) {
            val tf = from.file + df
            if (tf !in 0..7) continue
            val targetSq = Square.of(tf, nextRank)
            val targetPiece = board[targetSq.index]
            if (targetPiece != null && targetPiece.color != color) {
                if (nextRank == promoRank) {
                    PROMOTION_TYPES.forEach { out.add(ChessMove(from, targetSq, promotion = it, isCapture = true)) }
                } else {
                    out.add(ChessMove(from, targetSq, isCapture = true))
                }
            } else if (epTarget != null && targetSq == epTarget) {
                val capturedSq = Square.of(tf, from.rank)
                val cap = board[capturedSq.index]
                if (cap != null && cap.color != color && cap.type == PieceType.PAWN) {
                    out.add(ChessMove(from, targetSq, isEnPassant = true, isCapture = true))
                }
            }
        }
    }

    private fun addJumpMoves(
        board: List<Piece?>,
        from: Square,
        color: PieceColor,
        offsets: Array<Pair<Int, Int>>,
        out: MutableList<ChessMove>
    ) {
        for ((df, dr) in offsets) {
            val tf = from.file + df
            val tr = from.rank + dr
            if (tf !in 0..7 || tr !in 0..7) continue
            val to = Square.of(tf, tr)
            val target = board[to.index]
            if (target == null) out.add(ChessMove(from, to))
            else if (target.color != color) out.add(ChessMove(from, to, isCapture = true))
        }
    }

    private fun addSlidingMoves(
        board: List<Piece?>,
        from: Square,
        color: PieceColor,
        dirs: Array<Pair<Int, Int>>,
        out: MutableList<ChessMove>
    ) {
        for ((df, dr) in dirs) {
            var tf = from.file + df
            var tr = from.rank + dr
            while (tf in 0..7 && tr in 0..7) {
                val to = Square.of(tf, tr)
                val target = board[to.index]
                if (target == null) {
                    out.add(ChessMove(from, to))
                } else {
                    if (target.color != color) out.add(ChessMove(from, to, isCapture = true))
                    break
                }
                tf += df
                tr += dr
            }
        }
    }

    private fun addCastlingMoves(
        board: List<Piece?>,
        color: PieceColor,
        rights: CastlingRights,
        out: MutableList<ChessMove>
    ) {
        val rank = if (color == PieceColor.WHITE) 0 else 7
        val kingSq = Square.of(4, rank)
        val king = board[kingSq.index]
        if (king?.type != PieceType.KING || king.color != color) return
        if (isSquareAttacked(board, kingSq, color.opposite())) return

        val canK = if (color == PieceColor.WHITE) rights.whiteKingSide else rights.blackKingSide
        if (canK) {
            val fSq = Square.of(5, rank)
            val gSq = Square.of(6, rank)
            val hSq = Square.of(7, rank)
            val rook = board[hSq.index]
            if (rook?.type == PieceType.ROOK && rook.color == color &&
                board[fSq.index] == null && board[gSq.index] == null &&
                !isSquareAttacked(board, fSq, color.opposite()) &&
                !isSquareAttacked(board, gSq, color.opposite())
            ) {
                out.add(ChessMove(kingSq, gSq, isCastleKingSide = true))
            }
        }

        val canQ = if (color == PieceColor.WHITE) rights.whiteQueenSide else rights.blackQueenSide
        if (canQ) {
            val dSq = Square.of(3, rank)
            val cSq = Square.of(2, rank)
            val bSq = Square.of(1, rank)
            val aSq = Square.of(0, rank)
            val rook = board[aSq.index]
            if (rook?.type == PieceType.ROOK && rook.color == color &&
                board[dSq.index] == null && board[cSq.index] == null && board[bSq.index] == null &&
                !isSquareAttacked(board, dSq, color.opposite()) &&
                !isSquareAttacked(board, cSq, color.opposite())
            ) {
                out.add(ChessMove(kingSq, cSq, isCastleQueenSide = true))
            }
        }
    }

    private fun isMoveLegal(scratch: MutableList<Piece?>, move: ChessMove, color: PieceColor): Boolean {
        val fromPiece = scratch[move.from.index] ?: return false
        val capPiece = scratch[move.to.index]
        var epSq: Square? = null
        var epPiece: Piece? = null

        scratch[move.from.index] = null
        scratch[move.to.index] = if (move.promotion != null) Piece(move.promotion, color) else fromPiece

        if (move.isEnPassant) {
            epSq = Square.of(move.to.file, move.from.rank)
            epPiece = scratch[epSq.index]
            scratch[epSq.index] = null
        }

        var rFrom: Square? = null
        var rTo: Square? = null
        if (move.isCastleKingSide) {
            rFrom = Square.of(7, move.from.rank)
            rTo = Square.of(5, move.from.rank)
            scratch[rTo.index] = scratch[rFrom.index]
            scratch[rFrom.index] = null
        } else if (move.isCastleQueenSide) {
            rFrom = Square.of(0, move.from.rank)
            rTo = Square.of(3, move.from.rank)
            scratch[rTo.index] = scratch[rFrom.index]
            scratch[rFrom.index] = null
        }

        val kingSq = findKing(scratch, color)
        val inCheck = kingSq == null || isSquareAttacked(scratch, kingSq, color.opposite())

        scratch[move.from.index] = fromPiece
        scratch[move.to.index] = capPiece
        if (epSq != null) scratch[epSq.index] = epPiece
        if (rFrom != null && rTo != null) {
            scratch[rFrom.index] = scratch[rTo.index]
            scratch[rTo.index] = null
        }
        return !inCheck
    }

    fun findKing(board: List<Piece?>, color: PieceColor): Square? {
        for (i in 0..63) {
            val p = board[i]
            if (p != null && p.color == color && p.type == PieceType.KING) return Square(i)
        }
        return null
    }

    fun isInCheck(board: List<Piece?>, color: PieceColor): Boolean {
        val kingSq = findKing(board, color) ?: return false
        return isSquareAttacked(board, kingSq, color.opposite())
    }

    fun isSquareAttacked(board: List<Piece?>, target: Square, byColor: PieceColor): Boolean {
        val tf = target.file
        val tr = target.rank
        val pawnRank = if (byColor == PieceColor.WHITE) tr - 1 else tr + 1
        if (pawnRank in 0..7) {
            for (df in arrayOf(-1, 1)) {
                val pf = tf + df
                if (pf in 0..7) {
                    val p = board[Square.of(pf, pawnRank).index]
                    if (p != null && p.color == byColor && p.type == PieceType.PAWN) return true
                }
            }
        }
        for ((df, dr) in KNIGHT_OFFSETS) {
            val nf = tf + df
            val nr = tr + dr
            if (nf in 0..7 && nr in 0..7) {
                val p = board[Square.of(nf, nr).index]
                if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) return true
            }
        }
        for ((df, dr) in QUEEN_DIRS) {
            val kf = tf + df
            val kr = tr + dr
            if (kf in 0..7 && kr in 0..7) {
                val p = board[Square.of(kf, kr).index]
                if (p != null && p.color == byColor && p.type == PieceType.KING) return true
            }
        }
        for ((df, dr) in BISHOP_DIRS) {
            var f = tf + df
            var r = tr + dr
            while (f in 0..7 && r in 0..7) {
                val p = board[Square.of(f, r).index]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) return true
                    break
                }
                f += df
                r += dr
            }
        }
        for ((df, dr) in ROOK_DIRS) {
            var f = tf + df
            var r = tr + dr
            while (f in 0..7 && r in 0..7) {
                val p = board[Square.of(f, r).index]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) return true
                    break
                }
                f += df
                r += dr
            }
        }
        return false
    }

    fun applyMove(snapshot: BoardSnapshot, move: ChessMove): Pair<BoardSnapshot, String> {
        val board = snapshot.board.toMutableList()
        val movingPiece = board[move.from.index] ?: error("No piece at ${move.from.algebraic()}")
        val preLegal = legalMoves(snapshot)
        val sanPrefix = buildSanPrefix(snapshot.board, movingPiece, move, preLegal)

        val isCapture = move.isCapture || board[move.to.index] != null
        board[move.from.index] = null
        board[move.to.index] = if (move.promotion != null) Piece(move.promotion, movingPiece.color) else movingPiece

        if (move.isEnPassant) {
            board[Square.of(move.to.file, move.from.rank).index] = null
        }
        if (move.isCastleKingSide) {
            val rf = Square.of(7, move.from.rank)
            val rt = Square.of(5, move.from.rank)
            board[rt.index] = board[rf.index]
            board[rf.index] = null
        } else if (move.isCastleQueenSide) {
            val rf = Square.of(0, move.from.rank)
            val rt = Square.of(3, move.from.rank)
            board[rt.index] = board[rf.index]
            board[rf.index] = null
        }

        val nextCastling = updateCastlingRights(snapshot.castlingRights, movingPiece, move)
        val nextEp = if (movingPiece.type == PieceType.PAWN && abs(move.to.rank - move.from.rank) == 2) {
            Square.of(move.from.file, (move.from.rank + move.to.rank) / 2)
        } else {
            null
        }
        val nextHalf = if (movingPiece.type == PieceType.PAWN || isCapture) 0 else snapshot.halfMoveClock + 1
        val nextTurn = snapshot.turn.opposite()
        val nextFull = if (snapshot.turn == PieceColor.BLACK) snapshot.fullMoveNumber + 1 else snapshot.fullMoveNumber

        val key = repetitionKey(board, nextTurn, nextCastling, nextEp)
        val nextCounts = snapshot.positionCounts.toMutableMap()
        val reps = (nextCounts[key] ?: 0) + 1
        nextCounts[key] = reps

        val nextLegal = legalMovesForBoard(board, nextTurn, nextCastling, nextEp)
        val inCheck = isInCheck(board, nextTurn)

        val status = when {
            nextLegal.isEmpty() && inCheck -> GameStatus.Checkmate(snapshot.turn)
            nextLegal.isEmpty() && !inCheck -> GameStatus.Stalemate
            reps >= 3 -> GameStatus.Draw("Threefold repetition")
            nextHalf >= 100 -> GameStatus.Draw("50-move rule")
            isInsufficientMaterial(board) -> GameStatus.Draw("Insufficient material")
            inCheck -> GameStatus.Check(nextTurn)
            else -> GameStatus.Ongoing
        }

        val suffix = when (status) {
            is GameStatus.Checkmate -> "#"
            is GameStatus.Check -> "+"
            else -> ""
        }

        return BoardSnapshot(
            board = board,
            turn = nextTurn,
            castlingRights = nextCastling,
            enPassantTarget = nextEp,
            halfMoveClock = nextHalf,
            fullMoveNumber = nextFull,
            status = status,
            positionCounts = nextCounts
        ) to (sanPrefix + suffix)
    }

    private fun buildSanPrefix(
        board: List<Piece?>,
        piece: Piece,
        move: ChessMove,
        legalMoves: List<ChessMove>
    ): String {
        if (move.isCastleKingSide) return "O-O"
        if (move.isCastleQueenSide) return "O-O-O"

        val isCapture = move.isCapture || board[move.to.index] != null
        if (piece.type == PieceType.PAWN) {
            val sb = StringBuilder()
            if (isCapture) sb.append('a' + move.from.file).append('x')
            sb.append(move.to.algebraic())
            if (move.promotion != null) sb.append('=').append(move.promotion.symbol)
            return sb.toString()
        }

        val amb = legalMoves.filter {
            it.from != move.from && it.to == move.to && board[it.from.index]?.type == piece.type
        }
        val disambig = when {
            amb.isEmpty() -> ""
            amb.none { it.from.file == move.from.file } -> "${'a' + move.from.file}"
            amb.none { it.from.rank == move.from.rank } -> "${move.from.rank + 1}"
            else -> move.from.algebraic()
        }
        return "${piece.type.symbol}$disambig${if (isCapture) "x" else ""}${move.to.algebraic()}"
    }

    private fun updateCastlingRights(rights: CastlingRights, movingPiece: Piece, move: ChessMove): CastlingRights {
        var wk = rights.whiteKingSide
        var wq = rights.whiteQueenSide
        var bk = rights.blackKingSide
        var bq = rights.blackQueenSide
        if (movingPiece.type == PieceType.KING) {
            if (movingPiece.color == PieceColor.WHITE) {
                wk = false; wq = false
            } else {
                bk = false; bq = false
            }
        }
        when (move.from.index) { 0 -> wq = false; 7 -> wk = false; 56 -> bq = false; 63 -> bk = false }
        when (move.to.index) { 0 -> wq = false; 7 -> wk = false; 56 -> bq = false; 63 -> bk = false }
        return CastlingRights(wk, wq, bk, bq)
    }

    private fun isInsufficientMaterial(board: List<Piece?>): Boolean {
        val white = mutableListOf<Pair<PieceType, Square>>()
        val black = mutableListOf<Pair<PieceType, Square>>()
        for (i in 0..63) {
            val p = board[i] ?: continue
            if (p.type == PieceType.PAWN || p.type == PieceType.ROOK || p.type == PieceType.QUEEN) return false
            if (p.type != PieceType.KING) {
                if (p.color == PieceColor.WHITE) white.add(p.type to Square(i))
                else black.add(p.type to Square(i))
            }
        }
        if (white.isEmpty() && black.isEmpty()) return true
        if (white.size <= 1 && black.isEmpty()) return true
        if (black.size <= 1 && white.isEmpty()) return true
        if (white.size == 1 && black.size == 1 &&
            white[0].first == PieceType.BISHOP && black[0].first == PieceType.BISHOP
        ) {
            val wLight = (white[0].second.file + white[0].second.rank) % 2 == 1
            val bLight = (black[0].second.file + black[0].second.rank) % 2 == 1
            if (wLight == bLight) return true
        }
        return false
    }

    private fun repetitionKey(
        board: List<Piece?>,
        turn: PieceColor,
        castling: CastlingRights,
        ep: Square?
    ): String {
        return BoardSnapshot(board, turn, castling, ep, 0, 1, GameStatus.Ongoing, emptyMap())
            .toFen()
            .substringBeforeLast(' ')
            .substringBeforeLast(' ')
    }
}
