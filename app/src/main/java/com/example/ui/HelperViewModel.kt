package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.GameSound
import com.example.audio.SoundManager
import com.example.chess.BoardSnapshot
import com.example.chess.BoardTheme
import com.example.chess.ChessBoardRules
import com.example.chess.ChessMove
import com.example.chess.EngineThinkMode
import com.example.chess.GameStatus
import com.example.chess.MoveHistoryEntry
import com.example.chess.MoveQuality
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.Square
import com.example.data.HelperSettings
import com.example.data.PreferencesRepository
import com.example.engine.GitHubEngineInstaller
import com.example.engine.HardwareProfile
import com.example.engine.InstallPhase
import com.example.engine.InstalledEngineFiles
import com.example.engine.StockfishUciBridge
import com.example.engine.UciEvalInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

data class PendingPromotion(
    val from: Square,
    val to: Square,
    val color: PieceColor,
    val choices: List<ChessMove>
)

sealed interface AppScreenPhase {
    data object HardwareAndInstall : AppScreenPhase
    data object HelperBoard : AppScreenPhase
}

data class HelperUiState(
    val screenPhase: AppScreenPhase = AppScreenPhase.HardwareAndInstall,
    val hardwareProfile: HardwareProfile? = null,
    val installPhase: InstallPhase = InstallPhase.CheckingHardware,
    val installedFiles: InstalledEngineFiles? = null,
    val engineIdName: String = "Stockfish 18",
    val isEngineReady: Boolean = false,
    val engineBootError: String? = null,
    val uciLogs: List<String> = emptyList(),

    // Helper Mode State (Stockfish plays stockfishSide; User inputs opponentSide moves)
    val showSideSelectionModal: Boolean = false,
    val stockfishSide: PieceColor = PieceColor.BLACK,
    val isBoardFlipped: Boolean = true,
    val initialSnapshot: BoardSnapshot = ChessBoardRules.initialSnapshot(),
    val liveSnapshot: BoardSnapshot = initialSnapshot,
    val moveHistory: List<MoveHistoryEntry> = emptyList(),
    val reviewPly: Int? = null,
    val selectedSquare: Square? = null,
    val legalTargets: List<ChessMove> = emptyList(),
    val pendingPromotion: PendingPromotion? = null,
    val isStockfishThinking: Boolean = false,
    val liveUciEval: UciEvalInfo = UciEvalInfo(),
    val lastStockfishMove: ChessMove? = null,
    val statusBannerText: String = "Select your side to start.",
    val helperErrorMessage: String? = null,

    val settings: HelperSettings = HelperSettings(),
    val showSettingsSheet: Boolean = false,
    val showThemesSheet: Boolean = false,
    val showInfoDialog: Boolean = false,
    val showCustomUrlDialog: Boolean = false,
    val showGameOverDialog: Boolean = false,
    val naturalTimerRemainingSec: Int = 0,
    val naturalTimerTotalSec: Int = 0,
    val predictedOpponentMove: ChessMove? = null
) {
    val opponentSide: PieceColor get() = stockfishSide.opposite()
    val isReviewing: Boolean get() = reviewPly != null

    val displayedThreatMove: ChessMove?
        get() = if (!isReviewing && settings.showOpponentThreatArrow) predictedOpponentMove else null

    val displayedSnapshot: BoardSnapshot
        get() = when (val ply = reviewPly) {
            null -> liveSnapshot
            0 -> initialSnapshot
            else -> moveHistory.getOrNull(ply - 1)?.snapshotAfter ?: liveSnapshot
        }

    val displayedMoveEntry: MoveHistoryEntry?
        get() = when (val ply = reviewPly) {
            null -> moveHistory.lastOrNull()
            0 -> null
            else -> moveHistory.getOrNull(ply - 1)
        }

    val displayedRedBlockMove: ChessMove?
        get() {
            val entry = displayedMoveEntry
            return if (isReviewing) {
                entry?.takeIf { it.isStockfishMove }?.move
            } else {
                lastStockfishMove
            }
        }

    val canUndoTurnPair: Boolean
        get() = moveHistory.isNotEmpty() && !isStockfishThinking

    val canStepBack: Boolean
        get() = moveHistory.isNotEmpty() && (reviewPly == null || reviewPly > 0)

    val canStepForward: Boolean
        get() = reviewPly != null && reviewPly < moveHistory.size
}

class HelperViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application)
    private val installer = GitHubEngineInstaller(application)
    private val uciBridge = StockfishUciBridge(application)
    private val soundManager = SoundManager(application)

    private val _uiState = MutableStateFlow(HelperUiState())
    val uiState: StateFlow<HelperUiState> = _uiState.asStateFlow()

    private var setupJob: Job? = null
    private var stockfishJob: Job? = null
    private var humanTimerJob: Job? = null
    private var previousWhiteEvalCp: Int? = null

    init {
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { settings ->
                soundManager.isEnabled = settings.soundEnabled
                _uiState.update { it.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            uciBridge.uciLogs.collect { logs ->
                _uiState.update { it.copy(uciLogs = logs) }
            }
        }
        runHardwareCheckAndSetup(forceRedownload = false)
    }

    fun runHardwareCheckAndSetup(forceRedownload: Boolean = false, customUrl: String? = null) {
        setupJob?.cancel()
        setupJob = viewModelScope.launch {
            val hw = installer.detectHardware()
            _uiState.update {
                it.copy(
                    screenPhase = AppScreenPhase.HardwareAndInstall,
                    hardwareProfile = hw,
                    installPhase = InstallPhase.CheckingHardware,
                    engineBootError = null,
                    isEngineReady = false
                )
            }

            val bundledEngine = if (!forceRedownload) installer.bundledNativeEngineFile() else null
            val files = if (bundledEngine != null) {
                val verified = installer.inspectInstalledFiles()
                _uiState.update {
                    it.copy(
                        installPhase = InstallPhase.Ready(verified, "Bundled APK (nativeLibraryDir)"),
                        installedFiles = verified
                    )
                }
                verified
            } else {
                val overrideUrl = customUrl ?: _uiState.value.settings.customReleaseUrl.takeIf { it.isNotBlank() }
                val installRes = installer.ensureInstalled(
                    hardware = hw,
                    releaseUrlOverride = overrideUrl,
                    forceRedownload = forceRedownload
                ) { phase ->
                    _uiState.update { it.copy(installPhase = phase) }
                }
                val fetched = installRes.getOrNull() ?: return@launch
                _uiState.update { it.copy(installedFiles = fetched) }
                fetched
            }

            val bootResult = uciBridge.bootEngine(files)
            bootResult.onSuccess { idName ->
                _uiState.update {
                    it.copy(
                        engineIdName = idName,
                        isEngineReady = true,
                        engineBootError = null,
                        screenPhase = AppScreenPhase.HelperBoard,
                        showSideSelectionModal = true
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isEngineReady = false,
                        engineBootError = err.message ?: "Failed to boot Stockfish 18 UCI engine."
                    )
                }
            }
        }
    }

    fun selectSide(chosenColor: PieceColor) {
        soundManager.play(GameSound.BUTTON)
        stockfishJob?.cancel()
        cancelAndResetHumanTimer()
        previousWhiteEvalCp = null

        val fresh = ChessBoardRules.initialSnapshot()
        val flipped = (chosenColor == PieceColor.BLACK)

        viewModelScope.launch {
            uciBridge.startNewGame()
        }

        val initialBanner = if (chosenColor == PieceColor.BLACK) {
            "Waiting for Opponent's (White) move..."
        } else {
            "Stockfish 18 is calculating White's opening move..."
        }

        _uiState.update {
            it.copy(
                showSideSelectionModal = false,
                showGameOverDialog = false,
                stockfishSide = chosenColor,
                isBoardFlipped = flipped,
                initialSnapshot = fresh,
                liveSnapshot = fresh,
                moveHistory = emptyList(),
                reviewPly = null,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null,
                isStockfishThinking = false,
                liveUciEval = UciEvalInfo(),
                lastStockfishMove = null,
                predictedOpponentMove = null,
                helperErrorMessage = null,
                statusBannerText = initialBanner,
                naturalTimerRemainingSec = 0,
                naturalTimerTotalSec = 0
            )
        }

        if (chosenColor == PieceColor.WHITE) {
            requestStockfishMove(fresh)
        }
    }

    fun openSideSelectionModal() {
        soundManager.play(GameSound.BUTTON)
        stockfishJob?.cancel()
        cancelAndResetHumanTimer()
        _uiState.update {
            it.copy(
                showSideSelectionModal = true,
                showGameOverDialog = false,
                isStockfishThinking = false,
                predictedOpponentMove = null
            )
        }
    }

    fun onSquareTapped(square: Square) {
        val state = _uiState.value
        val activeSnapshot = state.displayedSnapshot
        if (state.isStockfishThinking || activeSnapshot.status.isGameOver) return
        if (activeSnapshot.turn != state.opponentSide) return

        val selected = state.selectedSquare
        if (selected != null) {
            if (selected == square) {
                _uiState.update { it.copy(selectedSquare = null, legalTargets = emptyList()) }
                return
            }
            val matching = state.legalTargets.filter { it.to == square }
            if (matching.isNotEmpty()) {
                if (matching.size > 1 && matching.any { it.promotion != null }) {
                    soundManager.play(GameSound.CLICK)
                    _uiState.update {
                        it.copy(
                            pendingPromotion = PendingPromotion(
                                from = selected,
                                to = square,
                                color = state.opponentSide,
                                choices = matching
                            )
                        )
                    }
                } else {
                    commitOpponentMove(matching.first())
                }
                return
            }
        }

        val piece = activeSnapshot.board[square.index]
        if (piece != null && piece.color == state.opponentSide) {
            soundManager.play(GameSound.CLICK)
            val targets = ChessBoardRules.legalMovesFrom(activeSnapshot, square)
            _uiState.update { it.copy(selectedSquare = square, legalTargets = targets) }
        } else {
            _uiState.update { it.copy(selectedSquare = null, legalTargets = emptyList()) }
        }
    }

    fun onPieceDragged(from: Square, to: Square) {
        val state = _uiState.value
        val activeSnapshot = state.displayedSnapshot
        if (state.isStockfishThinking || activeSnapshot.status.isGameOver) return
        if (activeSnapshot.turn != state.opponentSide || from == to) return

        val legalFrom = ChessBoardRules.legalMovesFrom(activeSnapshot, from)
        val matching = legalFrom.filter { it.to == to }
        if (matching.isEmpty()) return

        if (matching.size > 1 && matching.any { it.promotion != null }) {
            soundManager.play(GameSound.CLICK)
            _uiState.update {
                it.copy(
                    selectedSquare = from,
                    legalTargets = legalFrom,
                    pendingPromotion = PendingPromotion(from, to, state.opponentSide, matching)
                )
            }
        } else {
            commitOpponentMove(matching.first())
        }
    }

    fun onPromotionChosen(type: PieceType) {
        val pending = _uiState.value.pendingPromotion ?: return
        val move = pending.choices.firstOrNull { it.promotion == type } ?: pending.choices.first()
        _uiState.update { it.copy(pendingPromotion = null) }
        commitOpponentMove(move)
    }

    fun dismissPromotion() {
        _uiState.update { it.copy(pendingPromotion = null) }
    }

    private fun commitOpponentMove(move: ChessMove) {
        cancelAndResetHumanTimer()
        val current = _uiState.value
        val baseHistory = if (current.reviewPly != null) {
            current.moveHistory.take(current.reviewPly)
        } else {
            current.moveHistory
        }
        val baseSnapshot = current.displayedSnapshot
        if (current.reviewPly != null) {
            previousWhiteEvalCp = baseHistory.lastOrNull { it.isStockfishMove }?.stockfishEvalCp
        }

        val (nextSnapshot, san) = ChessBoardRules.applyMove(baseSnapshot, move)
        val ply = baseHistory.size + 1

        playSoundForMove(move, nextSnapshot, current.stockfishSide)

        val entry = MoveHistoryEntry(
            move = move,
            san = san,
            uci = move.toUci(),
            mover = current.opponentSide,
            ply = ply,
            isStockfishMove = false,
            snapshotAfter = nextSnapshot
        )

        val banner = if (nextSnapshot.status.isGameOver) {
            formatGameOverBanner(nextSnapshot.status, current.stockfishSide)
        } else {
            "Opponent played ${move.toUci()}. Stockfish 18 calculating..."
        }

        _uiState.update {
            it.copy(
                liveSnapshot = nextSnapshot,
                moveHistory = baseHistory + entry,
                reviewPly = null,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null,
                lastStockfishMove = null,
                predictedOpponentMove = null,
                helperErrorMessage = null,
                statusBannerText = banner,
                showGameOverDialog = nextSnapshot.status.isGameOver,
                naturalTimerRemainingSec = 0,
                naturalTimerTotalSec = 0
            )
        }

        if (!nextSnapshot.status.isGameOver) {
            requestStockfishMove(nextSnapshot)
        }
    }

    fun recalculateStockfishFromReview() {
        val current = _uiState.value
        val targetPly = current.reviewPly ?: return
        val baseSnapshot = current.displayedSnapshot
        if (current.isStockfishThinking || baseSnapshot.status.isGameOver) return
        if (baseSnapshot.turn != current.stockfishSide) return

        soundManager.play(GameSound.BUTTON)
        stockfishJob?.cancel()
        cancelAndResetHumanTimer()

        val baseHistory = current.moveHistory.take(targetPly)
        previousWhiteEvalCp = baseHistory.lastOrNull { it.isStockfishMove }?.stockfishEvalCp
        val restoredSfMove = baseHistory.lastOrNull()?.takeIf { it.isStockfishMove }?.move

        _uiState.update {
            it.copy(
                liveSnapshot = baseSnapshot,
                moveHistory = baseHistory,
                reviewPly = null,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null,
                lastStockfishMove = restoredSfMove,
                predictedOpponentMove = null,
                helperErrorMessage = null,
                showGameOverDialog = false,
                statusBannerText = "Recalculating Stockfish 18 from Ply #$targetPly...",
                naturalTimerRemainingSec = 0,
                naturalTimerTotalSec = 0
            )
        }

        requestStockfishMove(baseSnapshot)
    }

    fun retryStockfishMove() {
        val current = _uiState.value
        val live = current.liveSnapshot
        if (current.isStockfishThinking) return
        if (live.turn != current.stockfishSide || live.status.isGameOver) return

        soundManager.play(GameSound.BUTTON)
        _uiState.update {
            it.copy(
                helperErrorMessage = null,
                reviewPly = null,
                selectedSquare = null,
                legalTargets = emptyList(),
                statusBannerText = "Retrying Stockfish 18 (${current.stockfishSide.displayName()})..."
            )
        }
        requestStockfishMove(live)
    }

    private fun requestStockfishMove(snapshotForEngine: BoardSnapshot) {
        stockfishJob?.cancel()
        _uiState.update {
            it.copy(
                isStockfishThinking = true,
                helperErrorMessage = null,
                predictedOpponentMove = null
            )
        }

        stockfishJob = viewModelScope.launch {
            val fen = snapshotForEngine.toFen()
            val goCmd = _uiState.value.settings.thinkMode.uciGoCommand

            val res = executeSearchWithSingleRetry(fen, goCmd, snapshotForEngine)

            res.onSuccess { (searchResult, sfMove) ->
                val stateNow = _uiState.value
                if (stateNow.liveSnapshot != snapshotForEngine) return@onSuccess

                val (afterSfSnapshot, san) = ChessBoardRules.applyMove(snapshotForEngine, sfMove)
                val ply = stateNow.moveHistory.size + 1
                playSoundForMove(sfMove, afterSfSnapshot, stateNow.stockfishSide)

                val whiteEvalCp = toWhiteCentipawns(
                    eval = searchResult.evalInfo,
                    sideToMove = snapshotForEngine.turn
                )
                val opponentQuality = classifyPreviousOpponentMove(
                    prevWhiteCp = previousWhiteEvalCp,
                    currWhiteCp = whiteEvalCp,
                    opponentSide = stateNow.opponentSide,
                    ply = ply - 1
                )
                previousWhiteEvalCp = whiteEvalCp

                val updatedHistory = stateNow.moveHistory.toMutableList()
                if (updatedHistory.isNotEmpty() && !updatedHistory.last().isStockfishMove && opponentQuality != null) {
                    val lastIdx = updatedHistory.lastIndex
                    updatedHistory[lastIdx] = updatedHistory[lastIdx].copy(quality = opponentQuality)
                }

                val sfEntry = MoveHistoryEntry(
                    move = sfMove,
                    san = san,
                    uci = searchResult.bestMoveUci,
                    mover = stateNow.stockfishSide,
                    ply = ply,
                    isStockfishMove = true,
                    quality = if (ply <= 4) MoveQuality.BOOK else MoveQuality.BEST,
                    stockfishEvalCp = whiteEvalCp,
                    stockfishMateIn = searchResult.evalInfo.mateIn,
                    snapshotAfter = afterSfSnapshot
                )

                val nextBanner = if (afterSfSnapshot.status.isGameOver) {
                    formatGameOverBanner(afterSfSnapshot.status, stateNow.stockfishSide)
                } else {
                    "Stockfish played ${searchResult.bestMoveUci}. Enter Opponent's next move."
                }

                val lastOpponentMove = stateNow.moveHistory.lastOrNull { !it.isStockfishMove }?.move
                val timerSeconds = if (stateNow.settings.humanTimerEnabled && !afterSfSnapshot.status.isGameOver) {
                    estimateHumanThinkSeconds(
                        move = sfMove,
                        snapshotBefore = snapshotForEngine,
                        eval = searchResult.evalInfo,
                        ply = ply,
                        lastOpponentMove = lastOpponentMove
                    )
                } else {
                    0
                }

                val predictedReplyMove = if (!afterSfSnapshot.status.isGameOver) {
                    searchResult.predictedOpponentReplyUci?.let { replyUci ->
                        ChessBoardRules.findLegalMoveFromUci(afterSfSnapshot, replyUci)
                    }
                } else {
                    null
                }

                _uiState.update {
                    it.copy(
                        liveSnapshot = afterSfSnapshot,
                        moveHistory = updatedHistory + sfEntry,
                        reviewPly = null,
                        selectedSquare = null,
                        legalTargets = emptyList(),
                        isStockfishThinking = false,
                        liveUciEval = searchResult.evalInfo,
                        lastStockfishMove = sfMove,
                        predictedOpponentMove = predictedReplyMove,
                        statusBannerText = nextBanner,
                        showGameOverDialog = afterSfSnapshot.status.isGameOver,
                        naturalTimerRemainingSec = timerSeconds,
                        naturalTimerTotalSec = timerSeconds
                    )
                }

                if (timerSeconds > 0) {
                    startHumanThinkTimer(timerSeconds)
                } else {
                    cancelAndResetHumanTimer()
                }
            }.onFailure { err ->
                if (err is CancellationException || !currentCoroutineContext().isActive) {
                    throw err
                }
                _uiState.update {
                    it.copy(
                        isStockfishThinking = false,
                        helperErrorMessage = err.message ?: "Stockfish UCI search error",
                        statusBannerText = "Engine error — tap Retry Bot to continue."
                    )
                }
            }
        }
    }

    private suspend fun executeSearchWithSingleRetry(
        fen: String,
        goCmd: String,
        snapshotForEngine: BoardSnapshot
    ): Result<Pair<com.example.engine.UciSearchResult, ChessMove>> {
        for (attempt in 1..2) {
            if (!currentCoroutineContext().isActive) {
                throw CancellationException("Stockfish search cancelled")
            }
            if (attempt == 2) {
                uciBridge.startNewGame()
            }
            val res = uciBridge.findBestMove(fen, goCmd) { eval ->
                _uiState.update { it.copy(liveUciEval = eval) }
            }
            val searchResult = res.getOrElse { err ->
                if (err is CancellationException) throw err
                if (attempt == 1) continue
                return Result.failure(err)
            }
            val legalMove = ChessBoardRules.findLegalMoveFromUci(snapshotForEngine, searchResult.bestMoveUci)
            if (legalMove != null) {
                return Result.success(searchResult to legalMove)
            }
            if (attempt == 2) {
                return Result.failure(
                    IllegalStateException("Stockfish returned illegal UCI move: ${searchResult.bestMoveUci}")
                )
            }
        }
        return Result.failure(IllegalStateException("Stockfish UCI search error"))
    }

    private fun estimateHumanThinkSeconds(
        move: ChessMove,
        snapshotBefore: BoardSnapshot,
        eval: UciEvalInfo,
        ply: Int,
        lastOpponentMove: ChessMove?
    ): Int {
        val (afterMoveSnapshot, _) = ChessBoardRules.applyMove(snapshotBefore, move)
        val isCheck = afterMoveSnapshot.status is GameStatus.Check || afterMoveSnapshot.status is GameStatus.Checkmate
        val isRecapture = lastOpponentMove != null && move.to == lastOpponentMove.to
        val isComplexOrHighSwing = abs(eval.scoreCp ?: 0) >= 150 || (!move.isCapture && eval.depth >= 12)

        val estimated = when {
            ply <= 6 -> Random.nextInt(3, 5)
            isRecapture -> Random.nextInt(3, 6)
            isCheck || move.promotion != null -> Random.nextInt(5, 10)
            isComplexOrHighSwing -> (Random.nextInt(8, 16) + Random.nextInt(-1, 2)).coerceIn(8, 15)
            else -> (Random.nextInt(5, 10) + Random.nextInt(-1, 2)).coerceIn(4, 11)
        }
        return estimated.coerceIn(3, 15)
    }

    private fun startHumanThinkTimer(totalSeconds: Int) {
        humanTimerJob?.cancel()
        if (totalSeconds <= 0) return
        humanTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1000L)
                remaining--
                _uiState.update { state ->
                    state.copy(naturalTimerRemainingSec = remaining.coerceAtLeast(0))
                }
            }
        }
    }

    private fun cancelAndResetHumanTimer() {
        humanTimerJob?.cancel()
        humanTimerJob = null
        _uiState.update {
            it.copy(naturalTimerRemainingSec = 0, naturalTimerTotalSec = 0)
        }
    }

    private fun toWhiteCentipawns(eval: UciEvalInfo, sideToMove: PieceColor): Int? {
        val mate = eval.mateIn
        if (mate != null) {
            val raw = if (mate > 0) 10_000 else -10_000
            return if (sideToMove == PieceColor.WHITE) raw else -raw
        }
        val cp = eval.scoreCp ?: return null
        return if (sideToMove == PieceColor.WHITE) cp else -cp
    }

    private fun classifyPreviousOpponentMove(
        prevWhiteCp: Int?,
        currWhiteCp: Int?,
        opponentSide: PieceColor,
        ply: Int
    ): MoveQuality? {
        if (prevWhiteCp == null || currWhiteCp == null || ply <= 0) return null
        val prevOpp = if (opponentSide == PieceColor.WHITE) prevWhiteCp else -prevWhiteCp
        val currOpp = if (opponentSide == PieceColor.WHITE) currWhiteCp else -currWhiteCp
        val cpLoss = (prevOpp - currOpp).coerceAtLeast(0)
        return when {
            ply <= 4 && cpLoss <= 30 -> MoveQuality.BOOK
            cpLoss <= 20 -> MoveQuality.BEST
            cpLoss <= 75 -> MoveQuality.GOOD
            cpLoss <= 185 -> MoveQuality.MISTAKE
            else -> MoveQuality.BAD
        }
    }

    fun undoLastTurnPair() {
        val current = _uiState.value
        if (!current.canUndoTurnPair) return
        soundManager.play(GameSound.BUTTON)
        stockfishJob?.cancel()
        cancelAndResetHumanTimer()

        var trimmed = current.moveHistory
        // If Stockfish moved last, pop Stockfish's move and then the Opponent's preceding move
        if (trimmed.isNotEmpty() && trimmed.last().isStockfishMove) {
            trimmed = trimmed.dropLast(1)
        }
        if (trimmed.isNotEmpty() && !trimmed.last().isStockfishMove) {
            trimmed = trimmed.dropLast(1)
        }

        val restoredSnapshot = trimmed.lastOrNull()?.snapshotAfter ?: current.initialSnapshot
        previousWhiteEvalCp = trimmed.lastOrNull { it.isStockfishMove }?.stockfishEvalCp
        val restoredSfMove = trimmed.lastOrNull()?.takeIf { it.isStockfishMove }?.move

        val banner = if (restoredSnapshot.turn == current.opponentSide) {
            if (restoredSfMove != null) {
                "Reverted last turn. Stockfish played ${restoredSfMove.toUci()}. Enter Opponent's next move."
            } else {
                "Waiting for Opponent's (${current.opponentSide.displayName()}) move..."
            }
        } else {
            "Reverted turn. Stockfish calculating..."
        }

        _uiState.update {
            it.copy(
                liveSnapshot = restoredSnapshot,
                moveHistory = trimmed,
                reviewPly = null,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null,
                lastStockfishMove = restoredSfMove,
                predictedOpponentMove = null,
                helperErrorMessage = null,
                statusBannerText = banner,
                showGameOverDialog = false,
                naturalTimerRemainingSec = 0,
                naturalTimerTotalSec = 0
            )
        }

        if (restoredSnapshot.turn == current.stockfishSide && !restoredSnapshot.status.isGameOver) {
            requestStockfishMove(restoredSnapshot)
        }
    }

    fun dismissGameOverDialog() {
        soundManager.play(GameSound.CLICK)
        _uiState.update { it.copy(showGameOverDialog = false) }
    }

    fun openGameOverDialog() {
        soundManager.play(GameSound.BUTTON)
        _uiState.update { it.copy(showGameOverDialog = true) }
    }

    fun stepBack() {
        val current = _uiState.value
        if (!current.canStepBack) return
        soundManager.play(GameSound.CLICK)
        val nextPly = (current.reviewPly ?: current.moveHistory.size) - 1
        _uiState.update {
            it.copy(
                reviewPly = nextPly.coerceAtLeast(0),
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null
            )
        }
    }

    fun stepForward() {
        val current = _uiState.value
        if (!current.canStepForward) return
        soundManager.play(GameSound.CLICK)
        val nextPly = (current.reviewPly ?: current.moveHistory.size) + 1
        _uiState.update {
            it.copy(
                reviewPly = if (nextPly >= current.moveHistory.size) null else nextPly,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null
            )
        }
    }

    fun jumpToPly(ply: Int) {
        val current = _uiState.value
        if (ply !in 0..current.moveHistory.size) return
        soundManager.play(GameSound.CLICK)
        _uiState.update {
            it.copy(
                reviewPly = if (ply == current.moveHistory.size) null else ply,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null
            )
        }
    }

    fun returnToLive() {
        soundManager.play(GameSound.BUTTON)
        _uiState.update {
            it.copy(
                reviewPly = null,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null
            )
        }
    }

    fun toggleBoardFlip() {
        soundManager.play(GameSound.BUTTON)
        _uiState.update { it.copy(isBoardFlipped = !it.isBoardFlipped) }
    }

    fun setBoardTheme(theme: BoardTheme) {
        soundManager.play(GameSound.CLICK)
        viewModelScope.launch { prefsRepo.setBoardTheme(theme) }
    }

    fun setThinkMode(mode: EngineThinkMode) {
        soundManager.play(GameSound.CLICK)
        viewModelScope.launch { prefsRepo.setThinkMode(mode) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSoundEnabled(enabled) }
        if (enabled) soundManager.play(GameSound.CLICK)
    }

    fun setShowCoordinates(show: Boolean) {
        soundManager.play(GameSound.CLICK)
        viewModelScope.launch { prefsRepo.setShowCoordinates(show) }
    }

    fun setShowLegalHints(show: Boolean) {
        soundManager.play(GameSound.CLICK)
        viewModelScope.launch { prefsRepo.setShowLegalHints(show) }
    }

    fun setShowEvalBadges(show: Boolean) {
        soundManager.play(GameSound.CLICK)
        viewModelScope.launch { prefsRepo.setShowEvalBadges(show) }
    }

    fun setHumanTimerEnabled(enabled: Boolean) {
        soundManager.play(GameSound.CLICK)
        viewModelScope.launch { prefsRepo.setHumanTimerEnabled(enabled) }
        if (!enabled) {
            cancelAndResetHumanTimer()
        }
    }

    fun setShowOpponentThreatArrow(show: Boolean) {
        soundManager.play(GameSound.CLICK)
        viewModelScope.launch { prefsRepo.setShowOpponentThreatArrow(show) }
    }

    fun saveCustomReleaseUrlAndRetry(url: String) {
        viewModelScope.launch {
            prefsRepo.setCustomReleaseUrl(url)
            _uiState.update { it.copy(showCustomUrlDialog = false) }
            runHardwareCheckAndSetup(forceRedownload = true, customUrl = url.takeIf { it.isNotBlank() })
        }
    }

    fun setShowSettingsSheet(show: Boolean) {
        if (show) soundManager.play(GameSound.BUTTON)
        _uiState.update { it.copy(showSettingsSheet = show) }
    }

    fun setShowThemesSheet(show: Boolean) {
        if (show) soundManager.play(GameSound.BUTTON)
        _uiState.update { it.copy(showThemesSheet = show) }
    }

    fun setShowInfoDialog(show: Boolean) {
        if (show) soundManager.play(GameSound.BUTTON)
        _uiState.update { it.copy(showInfoDialog = show) }
    }

    fun setShowCustomUrlDialog(show: Boolean) {
        _uiState.update { it.copy(showCustomUrlDialog = show) }
    }

    private fun playSoundForMove(move: ChessMove, nextSnapshot: BoardSnapshot, stockfishSide: PieceColor) {
        when (val st = nextSnapshot.status) {
            is GameStatus.Checkmate -> {
                soundManager.play(if (st.winner == stockfishSide) GameSound.WIN else GameSound.LOSE)
            }
            is GameStatus.Stalemate, is GameStatus.Draw -> soundManager.play(GameSound.DRAW)
            is GameStatus.Check -> soundManager.play(GameSound.CHECK)
            is GameStatus.Ongoing -> {
                when {
                    move.promotion != null -> soundManager.play(GameSound.PROMOTE)
                    move.isCastleKingSide || move.isCastleQueenSide -> soundManager.play(GameSound.CASTLE)
                    else -> soundManager.play(GameSound.MOVE)
                }
            }
        }
    }

    private fun formatGameOverBanner(status: GameStatus, stockfishSide: PieceColor): String {
        return when (status) {
            is GameStatus.Checkmate -> {
                if (status.winner == stockfishSide) "Checkmate! Stockfish (${stockfishSide.displayName()}) won."
                else "Checkmate! Opponent (${status.winner.displayName()}) won."
            }
            is GameStatus.Stalemate -> "Stalemate — Game Drawn."
            is GameStatus.Draw -> "Draw — ${status.reason}."
            else -> ""
        }
    }

    override fun onCleared() {
        super.onCleared()
        humanTimerJob?.cancel()
        stockfishJob?.cancel()
        setupJob?.cancel()
        uciBridge.shutdown()
        soundManager.release()
    }
}
