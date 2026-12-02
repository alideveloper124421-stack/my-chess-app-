package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.chess.BoardTheme
import com.example.chess.EngineThinkMode
import com.example.chess.GameStatus
import com.example.chess.MoveHistoryEntry
import com.example.chess.MoveQuality
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.data.HelperSettings
import com.example.engine.GitHubEngineInstaller
import com.example.engine.HardwareProfile
import com.example.engine.InstallPhase
import com.example.engine.UciEvalInfo
import com.example.ui.components.ChessBoardView
import com.example.ui.theme.BrassGold
import com.example.ui.theme.CrimsonCheck
import com.example.ui.theme.CyanHint
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.SlateTextMuted

@Composable
fun GlitchChessHelperApp(viewModel: HelperViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler(enabled = uiState.isReviewing || uiState.showInfoDialog || uiState.showGameOverDialog) {
        when {
            uiState.showInfoDialog -> viewModel.setShowInfoDialog(false)
            uiState.showGameOverDialog -> viewModel.dismissGameOverDialog()
            uiState.isReviewing -> viewModel.returnToLive()
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(innerPadding)
        ) {
            when (uiState.screenPhase) {
                AppScreenPhase.HardwareAndInstall -> StartupInstallerScreen(
                    uiState = uiState,
                    onRetry = { viewModel.runHardwareCheckAndSetup(forceRedownload = false) },
                    onForceRedownload = { viewModel.runHardwareCheckAndSetup(forceRedownload = true) },
                    onOpenCustomUrl = { viewModel.setShowCustomUrlDialog(true) }
                )

                AppScreenPhase.HelperBoard -> HelperBoardScreen(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
        }
    }

    if (uiState.showSideSelectionModal) {
        SideSelectionDialog(
            engineName = uiState.engineIdName,
            onSelectWhite = { viewModel.selectSide(PieceColor.WHITE) },
            onSelectBlack = { viewModel.selectSide(PieceColor.BLACK) }
        )
    }

    uiState.pendingPromotion?.let { pending ->
        PromotionPickerDialog(
            pending = pending,
            onSelect = viewModel::onPromotionChosen,
            onDismiss = viewModel::dismissPromotion
        )
    }

    if (uiState.showThemesSheet) {
        BoardThemeSheet(
            selectedTheme = uiState.settings.boardTheme,
            onSelectTheme = viewModel::setBoardTheme,
            onDismiss = { viewModel.setShowThemesSheet(false) }
        )
    }

    if (uiState.showSettingsSheet) {
        HelperSettingsSheet(
            settings = uiState.settings,
            engineName = uiState.engineIdName,
            onThinkModeSelected = viewModel::setThinkMode,
            onToggleSound = viewModel::setSoundEnabled,
            onToggleCoordinates = viewModel::setShowCoordinates,
            onToggleLegalHints = viewModel::setShowLegalHints,
            onToggleEvalBadges = viewModel::setShowEvalBadges,
            onToggleHumanTimer = viewModel::setHumanTimerEnabled,
            onToggleThreatArrow = viewModel::setShowOpponentThreatArrow,
            onFlipBoard = viewModel::toggleBoardFlip,
            onReinstallEngine = {
                viewModel.setShowSettingsSheet(false)
                viewModel.runHardwareCheckAndSetup(forceRedownload = true)
            },
            onDismiss = { viewModel.setShowSettingsSheet(false) }
        )
    }

    if (uiState.showInfoDialog) {
        HelperGuideDialog(onDismiss = { viewModel.setShowInfoDialog(false) })
    }

    if (uiState.showGameOverDialog && uiState.liveSnapshot.status.isGameOver) {
        GameOverResultDialog(
            uiState = uiState,
            onPlayAgain = { viewModel.selectSide(uiState.stockfishSide) },
            onSwitchSide = { viewModel.openSideSelectionModal() },
            onReviewBoard = { viewModel.dismissGameOverDialog() }
        )
    }

    if (uiState.showCustomUrlDialog) {
        CustomReleaseUrlDialog(
            currentUrl = uiState.settings.customReleaseUrl.ifBlank {
                GitHubEngineInstaller.GITHUB_ENGINE_RELEASE_URL
            },
            onConfirm = viewModel::saveCustomReleaseUrlAndRetry,
            onDismiss = { viewModel.setShowCustomUrlDialog(false) }
        )
    }
}

@Composable
private fun StartupInstallerScreen(
    uiState: HelperUiState,
    onRetry: () -> Unit,
    onForceRedownload: () -> Unit,
    onOpenCustomUrl: () -> Unit
) {
    val hw = uiState.hardwareProfile
    val phase = uiState.installPhase

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        Image(
            painter = painterResource(id = R.drawable.piece_white_knight),
            contentDescription = "Glitch Chess",
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Glitch Chess Helper",
            style = MaterialTheme.typography.headlineLarge,
            color = BrassGold
        )
        Text(
            text = "Stockfish 18 UCI Engine • Zero Custom AI",
            style = MaterialTheme.typography.bodyMedium,
            color = SlateTextMuted
        )

        Spacer(Modifier.height(20.dp))

        // Hardware Check Card
        HardwareCheckCard(hw = hw, installed = uiState.installedFiles)

        Spacer(Modifier.height(14.dp))

        // Installer & Boot Status Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Engine Setup & UCI Boot",
                    style = MaterialTheme.typography.titleMedium,
                    color = BrassGold
                )
                Spacer(Modifier.height(10.dp))

                when (phase) {
                    is InstallPhase.CheckingHardware -> {
                        ProgressStatusRow("Scanning CPU ABI, NEON/DotProd/AVX2 & filesDir...")
                    }
                    is InstallPhase.QueryingGitHub -> {
                        ProgressStatusRow("Querying GitHub Releases API...")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = phase.url,
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = SlateTextMuted
                        )
                    }
                    is InstallPhase.Downloading -> {
                        Text(
                            text = "Downloading ${phase.assetName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        if (phase.totalBytes > 0) {
                            LinearProgressIndicator(
                                progress = { phase.progress },
                                color = BrassGold,
                                trackColor = ObsidianSurfaceHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Spacer(Modifier.height(6.dp))
                            val mbRead = phase.bytesRead / (1024f * 1024f)
                            val mbTotal = phase.totalBytes / (1024f * 1024f)
                            Text(
                                text = "%.1f / %.1f MB (%d%%)".format(mbRead, mbTotal, (phase.progress * 100).toInt()),
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = BrassGold
                            )
                        } else {
                            LinearProgressIndicator(
                                color = BrassGold,
                                trackColor = ObsidianSurfaceHigh,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    is InstallPhase.Extracting -> {
                        ProgressStatusRow("Extracting ${phase.assetName} into filesDir/stockfish18/...")
                    }
                    is InstallPhase.VerifyingIntegrity -> {
                        ProgressStatusRow("Enforcing setReadOnly() & verifying SHA-256...")
                    }
                    is InstallPhase.Ready -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Stockfish files verified (${phase.releaseTag})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EmeraldAccent
                            )
                        }
                        if (uiState.engineBootError == null && !uiState.isEngineReady) {
                            Spacer(Modifier.height(8.dp))
                            ProgressStatusRow("Booting UCI handshake (uci -> uciok -> isready -> readyok)...")
                        }
                    }
                    is InstallPhase.Failed -> {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = CrimsonCheck, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = phase.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonCheck
                            )
                        }
                    }
                }

                uiState.engineBootError?.let { bootErr ->
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CrimsonCheck.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CrimsonCheck.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = bootErr,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        if (uiState.uciLogs.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0A0D12),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("UCI Console", fontFamily = MonoFontFamily, fontSize = 11.sp, color = BrassGold)
                    Spacer(Modifier.height(4.dp))
                    uiState.uciLogs.takeLast(8).forEach { line ->
                        Text(
                            text = line,
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp,
                            color = SlateTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (phase is InstallPhase.Failed || uiState.engineBootError != null) {
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = BrassGold, contentColor = ObsidianBg),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("btn_retry_setup")
                ) {
                    Text("Retry Boot", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onForceRedownload,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Re-fetch GitHub", color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onOpenCustomUrl) {
                Text("Set Custom GitHub Release URL", color = CyanHint)
            }
        }
    }
}

@Composable
private fun HardwareCheckCard(
    hw: HardwareProfile?,
    installed: com.example.engine.InstalledEngineFiles?
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Device Hardware Check", style = MaterialTheme.typography.titleMedium, color = BrassGold)
            InfoKeyValue("Primary ABI", hw?.primaryAbi ?: "Detecting...")
            InfoKeyValue("Supported ABIs", hw?.supportedAbis?.joinToString(", ") ?: "...")
            val cpuFeatures = buildList {
                if (hw?.hasDotProd == true) add("DOTPROD")
                if (hw?.hasNeon == true) add("NEON")
                if (hw?.hasAvx2 == true) add("AVX2")
                if (hw?.hasSse41 == true) add("SSE4.1")
            }.ifEmpty { listOf("Standard Baseline") }.joinToString(" • ")
            InfoKeyValue("CPU Instructions", cpuFeatures)
            InfoKeyValue("Target Package", hw?.recommendedFlavor ?: "...")
            InfoKeyValue(
                "Storage (filesDir)",
                if (installed?.isComplete == true) "Verified Read-Only (${installed.engineBinary?.name})" else "Pending Setup"
            )
            installed?.sha256?.let { sha ->
                InfoKeyValue("SHA-256", "${sha.take(16)}...")
            }
        }
    }
}

@Composable
private fun InfoKeyValue(key: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = key, style = MaterialTheme.typography.bodyMedium, color = SlateTextMuted)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProgressStatusRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = BrassGold
        )
        Spacer(Modifier.width(10.dp))
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SideSelectionDialog(
    engineName: String,
    onSelectWhite: () -> Unit,
    onSelectBlack: () -> Unit
) {
    Dialog(onDismissRequest = {}) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.5.dp, BrassGold.copy(alpha = 0.7f))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Select Your Side",
                    style = MaterialTheme.typography.headlineSmall,
                    color = BrassGold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$engineName will play for your chosen color. Enter your opponent's moves on the board.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateTextMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SideChoiceButton(
                        label = "Play as White",
                        subLabel = "Stockfish opens",
                        pieceRes = R.drawable.piece_white_king,
                        testTag = "btn_side_white",
                        onClick = onSelectWhite,
                        modifier = Modifier.weight(1f)
                    )
                    SideChoiceButton(
                        label = "Play as Black",
                        subLabel = "Opponent opens",
                        pieceRes = R.drawable.piece_black_king,
                        testTag = "btn_side_black",
                        onClick = onSelectBlack,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SideChoiceButton(
    label: String,
    subLabel: String,
    @DrawableRes pieceRes: Int,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurfaceHigh,
        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.55f)),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = pieceRes),
                contentDescription = label,
                modifier = Modifier.size(50.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(text = label, style = MaterialTheme.typography.titleMedium, color = BrassGold)
            Text(text = subLabel, style = MaterialTheme.typography.labelSmall, color = SlateTextMuted)
        }
    }
}

@Composable
private fun HelperBoardScreen(
    uiState: HelperUiState,
    viewModel: HelperViewModel
) {
    val displayed = uiState.displayedSnapshot
    val isWaitingForOpponent = !displayed.status.isGameOver &&
        displayed.turn == uiState.opponentSide &&
        !uiState.isStockfishThinking

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isSideBySideMode = maxHeight < 560.dp || maxWidth > maxHeight * 0.92f
        val isNarrowPortrait = !isSideBySideMode && maxWidth < 360.dp

        when {
            // Mode 1: Split-Screen / Floating Window / Short-Height Mode
            isSideBySideMode -> {
                val availH = (maxHeight - 8.dp).coerceAtLeast(120.dp)
                val minHudWidth = 148.dp
                val maxBoardForHud = (maxWidth - 8.dp - 6.dp - minHudWidth)
                    .coerceAtLeast(maxWidth * 0.56f)
                val boardModifier = if (availH <= maxBoardForHud) {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                } else {
                    Modifier
                        .width(maxBoardForHud)
                        .aspectRatio(1f)
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        ChessBoardView(
                            snapshot = displayed,
                            boardTheme = uiState.settings.boardTheme,
                            isFlipped = uiState.isBoardFlipped,
                            selectedSquare = uiState.selectedSquare,
                            legalTargets = uiState.legalTargets,
                            lastMoveEntry = uiState.displayedMoveEntry,
                            stockfishRedBlockMove = uiState.displayedRedBlockMove,
                            threatArrowMove = uiState.displayedThreatMove,
                            showCoordinates = uiState.settings.showCoordinates,
                            showLegalHints = uiState.settings.showLegalHints,
                            showEvalBadges = uiState.settings.showEvalBadges,
                            interactive = isWaitingForOpponent,
                            onSquareTapped = viewModel::onSquareTapped,
                            onPieceDragged = viewModel::onPieceDragged,
                            modifier = boardModifier
                        )
                    }

                    CompactMultiWindowHud(
                        uiState = uiState,
                        viewModel = viewModel,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }

            // Mode 2: Narrow Portrait Split-Screen
            isNarrowPortrait -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TopHelperBar(uiState = uiState, viewModel = viewModel, compact = true)
                        StatusBannerCard(
                            uiState = uiState,
                            onRetryBot = viewModel::retryStockfishMove,
                            compact = true
                        )
                        MoveStrip(
                            moves = uiState.moveHistory,
                            activePly = uiState.reviewPly ?: uiState.moveHistory.size,
                            showEvalBadges = uiState.settings.showEvalBadges,
                            onSelectPly = viewModel::jumpToPly,
                            compact = true
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ChessBoardView(
                            snapshot = displayed,
                            boardTheme = uiState.settings.boardTheme,
                            isFlipped = uiState.isBoardFlipped,
                            selectedSquare = uiState.selectedSquare,
                            legalTargets = uiState.legalTargets,
                            lastMoveEntry = uiState.displayedMoveEntry,
                            stockfishRedBlockMove = uiState.displayedRedBlockMove,
                            threatArrowMove = uiState.displayedThreatMove,
                            showCoordinates = uiState.settings.showCoordinates,
                            showLegalHints = uiState.settings.showLegalHints,
                            showEvalBadges = uiState.settings.showEvalBadges,
                            interactive = isWaitingForOpponent,
                            onSquareTapped = viewModel::onSquareTapped,
                            onPieceDragged = viewModel::onPieceDragged,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PortraitStatusPills(uiState = uiState, viewModel = viewModel, compact = true)
                        HelperControlDock(uiState = uiState, viewModel = viewModel, compact = true)
                    }
                }
            }

            // Mode 3: Full-Screen Portrait
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .widthIn(max = 560.dp)
                        .align(Alignment.Center),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TopHelperBar(uiState = uiState, viewModel = viewModel, compact = false)
                        StatusBannerCard(
                            uiState = uiState,
                            onRetryBot = viewModel::retryStockfishMove,
                            compact = false
                        )
                        MoveStrip(
                            moves = uiState.moveHistory,
                            activePly = uiState.reviewPly ?: uiState.moveHistory.size,
                            showEvalBadges = uiState.settings.showEvalBadges,
                            onSelectPly = viewModel::jumpToPly,
                            compact = false
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ChessBoardView(
                            snapshot = displayed,
                            boardTheme = uiState.settings.boardTheme,
                            isFlipped = uiState.isBoardFlipped,
                            selectedSquare = uiState.selectedSquare,
                            legalTargets = uiState.legalTargets,
                            lastMoveEntry = uiState.displayedMoveEntry,
                            stockfishRedBlockMove = uiState.displayedRedBlockMove,
                            threatArrowMove = uiState.displayedThreatMove,
                            showCoordinates = uiState.settings.showCoordinates,
                            showLegalHints = uiState.settings.showLegalHints,
                            showEvalBadges = uiState.settings.showEvalBadges,
                            interactive = isWaitingForOpponent,
                            onSquareTapped = viewModel::onSquareTapped,
                            onPieceDragged = viewModel::onPieceDragged,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 520.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PortraitStatusPills(uiState = uiState, viewModel = viewModel, compact = false)
                        HelperControlDock(uiState = uiState, viewModel = viewModel, compact = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun PortraitStatusPills(
    uiState: HelperUiState,
    viewModel: HelperViewModel,
    compact: Boolean
) {
    val displayed = uiState.displayedSnapshot
    AnimatedVisibility(visible = uiState.isReviewing) {
        val isOpponentTurnToFix = !displayed.status.isGameOver && displayed.turn == uiState.opponentSide
        val isStockfishTurnToRerun = !displayed.status.isGameOver && displayed.turn == uiState.stockfishSide

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = CyanHint.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, CyanHint.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = !isStockfishTurnToRerun) { viewModel.returnToLive() }
                .testTag("review_branch_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 5.dp else 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isOpponentTurnToFix -> {
                        Text(
                            text = "Ply #${uiState.reviewPly} • Move a piece to fix",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (compact) 11.sp else 12.sp,
                            color = CyanHint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Resume Live",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (compact) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrassGold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { viewModel.returnToLive() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("btn_resume_live")
                        )
                    }
                    isStockfishTurnToRerun -> {
                        Text(
                            text = "Ply #${uiState.reviewPly}",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (compact) 11.sp else 12.sp,
                            color = CyanHint
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = BrassGold.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, BrassGold),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.recalculateStockfishFromReview() }
                                .testTag("btn_rerun_bot")
                        ) {
                            Text(
                                text = "Re-run Bot",
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = if (compact) 11.sp else 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = BrassGold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = "Resume Live",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (compact) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrassGold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { viewModel.returnToLive() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("btn_resume_live")
                        )
                    }
                    else -> {
                        Text(
                            text = "Ply #${uiState.reviewPly}",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (compact) 11.sp else 12.sp,
                            color = CyanHint
                        )
                        Text(
                            text = "Resume Live",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (compact) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrassGold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { viewModel.returnToLive() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("btn_resume_live")
                        )
                    }
                }
            }
        }
    }

    AnimatedVisibility(visible = uiState.liveSnapshot.status.isGameOver && !uiState.showGameOverDialog) {
        GameOverReopenPill(
            onClick = viewModel::openGameOverDialog,
            compact = compact
        )
    }
}

@Composable
private fun GameOverReopenPill(
    onClick: () -> Unit,
    compact: Boolean
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BrassGold.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.75f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("btn_reopen_result")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 5.dp else 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Match Finished • Tap to View Result",
                style = MaterialTheme.typography.labelLarge,
                fontSize = if (compact) 11.sp else 13.sp,
                fontWeight = FontWeight.Bold,
                color = BrassGold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactMultiWindowHud(
    uiState: HelperUiState,
    viewModel: HelperViewModel,
    modifier: Modifier = Modifier
) {
    val evalStr = formatEvalScore(uiState.liveUciEval)
    val displayedStatus = uiState.displayedSnapshot.status
    val turnIndicator = when {
        uiState.helperErrorMessage != null -> "Error"
        uiState.isStockfishThinking -> "Thinking..."
        displayedStatus is GameStatus.Checkmate -> "Checkmate"
        displayedStatus is GameStatus.Stalemate -> "Stalemate"
        displayedStatus is GameStatus.Draw -> "Draw"
        uiState.isReviewing -> "Review #${uiState.reviewPly}"
        uiState.displayedSnapshot.turn == uiState.opponentSide -> "Your Turn"
        else -> "Stockfish"
    }
    val sfMoveText = uiState.lastStockfishMove?.toUci()
        ?: uiState.displayedMoveEntry?.takeIf { it.isStockfishMove }?.uci
        ?: "--"

    Column(
        modifier = modifier
            .background(ObsidianSurface.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .border(1.dp, ObsidianBorder.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // 1. Compact Top Bar: Side indicator + Theme + Switch Side + Settings
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianSurfaceHigh)
                    .border(1.dp, ObsidianBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Image(
                    painter = painterResource(
                        id = if (uiState.stockfishSide == PieceColor.WHITE) R.drawable.piece_white_king
                        else R.drawable.piece_black_king
                    ),
                    contentDescription = "Your side: ${uiState.stockfishSide.displayName()}",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (uiState.stockfishSide == PieceColor.WHITE) "W" else "B",
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = BrassGold
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianSurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { viewModel.setShowThemesSheet(true) }
                        .testTag("btn_themes")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Palette,
                            contentDescription = "Board themes",
                            tint = BrassGold,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianSurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { viewModel.openSideSelectionModal() }
                        .testTag("btn_compact_switch_side")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.ui_btn_new2),
                            contentDescription = "Switch side",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(20.dp).clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianSurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { viewModel.setShowSettingsSheet(true) }
                        .testTag("btn_menu")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.ui_btn_menu2),
                            contentDescription = "Settings",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(20.dp).clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }

        // 2. Compact Status & Move Pill
        val borderColor = when {
            uiState.helperErrorMessage != null -> CrimsonCheck
            uiState.lastStockfishMove != null -> Color(0xFFFF3B5C)
            displayedStatus is GameStatus.Check -> CrimsonCheck
            else -> ObsidianBorder
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = ObsidianSurfaceHigh,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.isStockfishThinking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = Color(0xFFFF3B5C)
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            text = turnIndicator,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                uiState.helperErrorMessage != null || displayedStatus is GameStatus.Checkmate -> CrimsonCheck
                                uiState.isStockfishThinking -> Color(0xFFFF6B81)
                                else -> EmeraldAccent
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = evalStr,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = BrassGold
                    )
                }

                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (uiState.helperErrorMessage != null) uiState.helperErrorMessage else "SF Move:",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.helperErrorMessage != null) CrimsonCheck else SlateTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (uiState.helperErrorMessage == null) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = sfMoveText,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = if (sfMoveText != "--") Color(0xFFFF5C77) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                val threatMove = uiState.displayedThreatMove
                val showCompactTimer = uiState.lastStockfishMove != null &&
                    uiState.settings.humanTimerEnabled &&
                    !displayedStatus.isGameOver
                if ((threatMove != null && !displayedStatus.isGameOver) || showCompactTimer) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (threatMove != null) Arrangement.SpaceBetween else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (threatMove != null && !displayedStatus.isGameOver) {
                            Text(
                                text = "Exp: ${threatMove.toUci()}",
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                color = CyanHint,
                                maxLines = 1
                            )
                        }
                        if (showCompactTimer) {
                            NaturalThinkTimerBadge(
                                remainingSec = uiState.naturalTimerRemainingSec,
                                totalSec = uiState.naturalTimerTotalSec,
                                compact = true
                            )
                        }
                    }
                }

                if (uiState.helperErrorMessage != null && !uiState.isStockfishThinking) {
                    Spacer(Modifier.height(5.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BrassGold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { viewModel.retryStockfishMove() }
                            .testTag("btn_retry_bot")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Retry Bot",
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = ObsidianBg,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. Compact Move Strip
        MoveStrip(
            moves = uiState.moveHistory,
            activePly = uiState.reviewPly ?: uiState.moveHistory.size,
            showEvalBadges = uiState.settings.showEvalBadges,
            onSelectPly = viewModel::jumpToPly,
            compact = true
        )

        if (uiState.isReviewing) {
            val isOpponentTurnToFix = !displayedStatus.isGameOver && uiState.displayedSnapshot.turn == uiState.opponentSide
            val isStockfishTurnToRerun = !displayedStatus.isGameOver && uiState.displayedSnapshot.turn == uiState.stockfishSide
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CyanHint.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, CyanHint.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isStockfishTurnToRerun) { viewModel.returnToLive() }
                    .testTag("review_branch_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        isOpponentTurnToFix -> {
                            Text(
                                text = "Ply #${uiState.reviewPly} • Move to fix",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanHint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Live",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrassGold,
                                modifier = Modifier
                                    .clickable { viewModel.returnToLive() }
                                    .testTag("btn_resume_live")
                            )
                        }
                        isStockfishTurnToRerun -> {
                            Text(
                                text = "Ply #${uiState.reviewPly}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanHint
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BrassGold.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, BrassGold),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.recalculateStockfishFromReview() }
                                    .testTag("btn_rerun_bot")
                            ) {
                                Text(
                                    text = "Re-run Bot",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrassGold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "Live",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrassGold,
                                modifier = Modifier
                                    .clickable { viewModel.returnToLive() }
                                    .testTag("btn_resume_live")
                            )
                        }
                        else -> {
                            Text(
                                text = "Ply #${uiState.reviewPly} • Resume Live",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrassGold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().testTag("btn_resume_live")
                            )
                        }
                    }
                }
            }
        } else if (uiState.liveSnapshot.status.isGameOver && !uiState.showGameOverDialog) {
            GameOverReopenPill(
                onClick = viewModel::openGameOverDialog,
                compact = true
            )
        }

        Spacer(Modifier.weight(1f))

        // 4. Compact 2x2 Control Grid
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompactGridButton(
                    iconRes = R.drawable.ui_btn_new2,
                    label = "New",
                    enabled = true,
                    testTag = "btn_new_side",
                    onClick = viewModel::openSideSelectionModal,
                    modifier = Modifier.weight(1f)
                )
                CompactGridButton(
                    iconRes = if (uiState.liveSnapshot.status.isGameOver) R.drawable.ui_btn_undo2_warning else R.drawable.ui_btn_undo2,
                    label = "Undo",
                    enabled = uiState.canUndoTurnPair,
                    testTag = "btn_undo_pair",
                    onClick = viewModel::undoLastTurnPair,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompactGridButton(
                    iconRes = R.drawable.ui_btn_back,
                    label = "Back",
                    enabled = uiState.canStepBack,
                    testTag = "btn_back",
                    onClick = viewModel::stepBack,
                    modifier = Modifier.weight(1f)
                )
                val isAtEndReview = uiState.isReviewing && !uiState.canStepForward
                CompactGridButton(
                    iconRes = if (isAtEndReview) R.drawable.ui_btn_return else R.drawable.ui_btn_forward,
                    label = if (isAtEndReview) "Live" else "Next",
                    enabled = uiState.canStepForward || uiState.isReviewing,
                    testTag = "btn_forward",
                    onClick = {
                        if (isAtEndReview) viewModel.returnToLive() else viewModel.stepForward()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CompactGridButton(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = ObsidianSurfaceHigh,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(5.dp))
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TopHelperBar(
    uiState: HelperUiState,
    viewModel: HelperViewModel,
    compact: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(
                id = if (uiState.stockfishSide == PieceColor.WHITE) R.drawable.piece_white_king else R.drawable.piece_black_king
            ),
            contentDescription = null,
            modifier = Modifier.size(if (compact) 22.dp else 28.dp)
        )
        Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (compact) {
                Text(
                    text = "${uiState.engineIdName} • ${uiState.stockfishSide.displayName()}",
                    style = MaterialTheme.typography.titleSmall,
                    color = BrassGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = uiState.engineIdName,
                    style = MaterialTheme.typography.titleMedium,
                    color = BrassGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "You: ${uiState.stockfishSide.displayName()} • Opponent: ${uiState.opponentSide.displayName()} • ${uiState.settings.thinkMode.badgeText}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val iconTouchModifier = if (compact) Modifier.size(38.dp) else Modifier.minimumInteractiveComponentSize()
        IconButton(
            onClick = { viewModel.setShowThemesSheet(true) },
            modifier = iconTouchModifier.testTag("btn_themes")
        ) {
            Icon(
                Icons.Outlined.Palette,
                contentDescription = "Board themes",
                tint = BrassGold,
                modifier = Modifier.size(if (compact) 20.dp else 24.dp)
            )
        }
        IconButton(
            onClick = { viewModel.setShowInfoDialog(true) },
            modifier = iconTouchModifier.testTag("btn_info")
        ) {
            Image(
                painter = painterResource(id = R.drawable.ui_btn_info2),
                contentDescription = "Helper guide",
                modifier = Modifier
                    .size(if (compact) 22.dp else 28.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
        }
        IconButton(
            onClick = { viewModel.setShowSettingsSheet(true) },
            modifier = iconTouchModifier.testTag("btn_menu")
        ) {
            Image(
                painter = painterResource(id = R.drawable.ui_btn_menu2),
                contentDescription = "Engine and board settings",
                modifier = Modifier
                    .size(if (compact) 22.dp else 28.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
        }
    }
}

private fun formatEvalScore(eval: UciEvalInfo): String = when {
    eval.mateIn != null -> "M${eval.mateIn}"
    eval.scoreCp != null -> {
        val pawns = eval.scoreCp / 100.0
        if (pawns >= 0) "+%.2f".format(pawns) else "%.2f".format(pawns)
    }
    else -> "--"
}

@Composable
private fun StatusBannerCard(
    uiState: HelperUiState,
    onRetryBot: () -> Unit,
    compact: Boolean = false
) {
    val eval = uiState.liveUciEval
    val evalStr = formatEvalScore(eval)

    val status = uiState.displayedSnapshot.status
    val borderColor = when {
        uiState.helperErrorMessage != null -> CrimsonCheck
        uiState.lastStockfishMove != null -> Color(0xFFFF3B5C)
        status is GameStatus.Check -> CrimsonCheck
        else -> ObsidianBorder
    }

    Surface(
        shape = RoundedCornerShape(if (compact) 10.dp else 12.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 6.dp else 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.isStockfishThinking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(if (compact) 14.dp else 16.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFFFF3B5C)
                    )
                    Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
                } else if (uiState.helperErrorMessage != null) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = "Engine error",
                        tint = CrimsonCheck,
                        modifier = Modifier.size(if (compact) 15.dp else 18.dp)
                    )
                    Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
                } else if (status is GameStatus.Check || status is GameStatus.Checkmate) {
                    Image(
                        painter = painterResource(id = R.drawable.ui_check),
                        contentDescription = "Check",
                        modifier = Modifier.size(if (compact) 15.dp else 18.dp)
                    )
                    Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
                } else if (status is GameStatus.Draw || status is GameStatus.Stalemate) {
                    Image(
                        painter = painterResource(id = R.drawable.ui_draw),
                        contentDescription = "Draw",
                        modifier = Modifier.size(if (compact) 15.dp else 18.dp)
                    )
                    Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.helperErrorMessage ?: uiState.statusBannerText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = if (compact) 12.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (uiState.helperErrorMessage != null) CrimsonCheck else MaterialTheme.colorScheme.onSurface,
                        maxLines = if (compact) 2 else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    val threatMove = uiState.displayedThreatMove
                    if (!compact && uiState.helperErrorMessage == null && threatMove != null && !status.isGameOver) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Expected opponent reply: ${threatMove.toUci()}",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CyanHint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (uiState.lastStockfishMove != null && uiState.settings.humanTimerEnabled && !status.isGameOver) {
                    Spacer(Modifier.width(6.dp))
                    NaturalThinkTimerBadge(
                        remainingSec = uiState.naturalTimerRemainingSec,
                        totalSec = uiState.naturalTimerTotalSec,
                        compact = compact
                    )
                }

                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianSurfaceHigh
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 2.dp else 4.dp)
                    ) {
                        Text(
                            text = evalStr,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 11.sp else 12.sp,
                            color = BrassGold
                        )
                        if (eval.depth > 0 && !compact) {
                            Text(
                                text = "d${eval.depth}",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = SlateTextMuted
                            )
                        }
                    }
                }
            }

            if (uiState.helperErrorMessage != null && !uiState.isStockfishThinking) {
                Spacer(Modifier.height(if (compact) 5.dp else 8.dp))
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = BrassGold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(onClick = onRetryBot)
                        .testTag("btn_retry_bot")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 8.dp)
                    ) {
                        Text(
                            text = "Retry Bot",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (compact) 11.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ObsidianBg
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NaturalThinkTimerBadge(
    remainingSec: Int,
    totalSec: Int,
    compact: Boolean
) {
    Crossfade(
        targetState = remainingSec > 0,
        label = "natural_think_timer_badge"
    ) { isCounting ->
        if (isCounting) {
            val progress = if (totalSec > 0) {
                (remainingSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = BrassGold.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.75f)),
                modifier = Modifier.testTag("badge_natural_timer_counting")
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (compact) 7.dp else 9.dp,
                        vertical = if (compact) 3.dp else 4.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        progress = { progress },
                        strokeWidth = 2.dp,
                        color = BrassGold,
                        trackColor = BrassGold.copy(alpha = 0.22f),
                        modifier = Modifier.size(if (compact) 11.dp else 13.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Think ${remainingSec}s",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 10.sp else 11.sp,
                        color = BrassGold,
                        maxLines = 1
                    )
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = EmeraldAccent.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.8f)),
                modifier = Modifier.testTag("badge_natural_timer_ready")
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (compact) 7.dp else 9.dp,
                        vertical = if (compact) 3.dp else 4.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "OK • Play Now",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 10.sp else 11.sp,
                        color = EmeraldAccent,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MoveStrip(
    moves: List<MoveHistoryEntry>,
    activePly: Int,
    showEvalBadges: Boolean,
    onSelectPly: (Int) -> Unit,
    compact: Boolean = false
) {
    val listState = rememberLazyListState()
    LaunchedEffect(moves.size, activePly) {
        if (moves.isNotEmpty()) {
            listState.animateScrollToItem((activePly - 1).coerceIn(0, moves.lastIndex))
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 30.dp else 36.dp)
    ) {
        if (moves.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 8.dp else 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (compact) "Red Block = Stockfish move" else "Red Block squares show Stockfish's chosen move",
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = if (compact) 11.sp else 12.sp,
                    color = SlateTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = if (compact) 2.dp else 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(moves, key = { it.ply }) { entry ->
                    val isSelected = entry.ply == activePly
                    val moveNum = (entry.ply + 1) / 2
                    val prefix = if (entry.mover == PieceColor.WHITE) "$moveNum." else ""
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = when {
                            isSelected -> BrassGold.copy(alpha = 0.22f)
                            entry.isStockfishMove -> Color(0x28FF1744)
                            else -> ObsidianSurfaceHigh
                        },
                        border = when {
                            isSelected -> BorderStroke(1.dp, BrassGold)
                            entry.isStockfishMove -> BorderStroke(0.7.dp, Color(0x88FF1744))
                            else -> null
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .clickable { onSelectPly(entry.ply) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = if (compact) 2.dp else 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (prefix.isNotEmpty()) {
                                Text(prefix, fontFamily = MonoFontFamily, fontSize = if (compact) 10.sp else 11.sp, color = SlateTextMuted)
                                Spacer(Modifier.width(2.dp))
                            }
                            Text(
                                text = entry.san,
                                fontFamily = MonoFontFamily,
                                fontWeight = if (entry.isStockfishMove) FontWeight.Bold else FontWeight.Medium,
                                fontSize = if (compact) 11.sp else 12.sp,
                                color = if (isSelected) BrassGold else MaterialTheme.colorScheme.onSurface
                            )
                            val q = entry.quality
                            if (showEvalBadges && q != null) {
                                Spacer(Modifier.width(3.dp))
                                Image(
                                    painter = painterResource(id = q.iconRes),
                                    contentDescription = q.label,
                                    modifier = Modifier.size(if (compact) 11.dp else 13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HelperControlDock(
    uiState: HelperUiState,
    viewModel: HelperViewModel,
    compact: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(if (compact) 12.dp else 16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = if (compact) 4.dp else 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockIconButton(
                iconRes = R.drawable.ui_btn_new2,
                label = if (compact) "New" else "Side/New",
                enabled = true,
                testTag = "btn_new_side",
                compact = compact,
                onClick = viewModel::openSideSelectionModal
            )
            DockIconButton(
                iconRes = if (uiState.liveSnapshot.status.isGameOver) R.drawable.ui_btn_undo2_warning else R.drawable.ui_btn_undo2,
                label = if (compact) "Undo" else "Undo Pair",
                enabled = uiState.canUndoTurnPair,
                testTag = "btn_undo_pair",
                compact = compact,
                onClick = viewModel::undoLastTurnPair
            )
            DockIconButton(
                iconRes = R.drawable.ui_btn_back,
                label = "Back",
                enabled = uiState.canStepBack,
                testTag = "btn_back",
                compact = compact,
                onClick = viewModel::stepBack
            )
            DockIconButton(
                iconRes = if (uiState.isReviewing && !uiState.canStepForward) R.drawable.ui_btn_return else R.drawable.ui_btn_forward,
                label = if (uiState.isReviewing && !uiState.canStepForward) "Live" else "Next",
                enabled = uiState.canStepForward || uiState.isReviewing,
                testTag = "btn_forward",
                compact = compact,
                onClick = {
                    if (uiState.isReviewing && !uiState.canStepForward) viewModel.returnToLive()
                    else viewModel.stepForward()
                }
            )
        }
    }
}

@Composable
private fun DockIconButton(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    testTag: String,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 2.dp else 4.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(if (compact) 28.dp else 34.dp)
                .clip(RoundedCornerShape(if (compact) 7.dp else 9.dp))
                .border(1.dp, ObsidianBorder, RoundedCornerShape(if (compact) 7.dp else 9.dp))
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = if (compact) 9.sp else 10.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else SlateTextMuted
        )
    }
}

@Composable
private fun PromotionPickerDialog(
    pending: PendingPromotion,
    onSelect: (PieceType) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Promote Opponent Pawn", style = MaterialTheme.typography.titleLarge, color = BrassGold)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    options.forEach { type ->
                        val piece = Piece(type, pending.color)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurfaceHigh,
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.95f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(type) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                Image(
                                    painter = painterResource(id = piece.drawableRes()),
                                    contentDescription = type.name,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BoardThemeSheet(
    selectedTheme: BoardTheme,
    onSelectTheme: (BoardTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Text("Board Themes", style = MaterialTheme.typography.headlineSmall, color = BrassGold)
            Text(
                text = "3D beveled tile skins (tm2_*), default wood grain (board800), & flat themes (tm_*)",
                style = MaterialTheme.typography.bodyMedium,
                color = SlateTextMuted
            )
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.height(400.dp)
            ) {
                items(BoardTheme.entries) { theme ->
                    val isSelected = theme == selectedTheme
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurfaceHigh,
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) BrassGold else ObsidianBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectTheme(theme) }
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1.45f)
                                    .clip(RoundedCornerShape(8.dp))
                            ) {
                                Image(
                                    painter = painterResource(id = theme.previewRes),
                                    contentDescription = theme.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(BrassGold),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = ObsidianBg, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = theme.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) BrassGold else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelperSettingsSheet(
    settings: HelperSettings,
    engineName: String,
    onThinkModeSelected: (EngineThinkMode) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onToggleCoordinates: (Boolean) -> Unit,
    onToggleLegalHints: (Boolean) -> Unit,
    onToggleEvalBadges: (Boolean) -> Unit,
    onToggleHumanTimer: (Boolean) -> Unit,
    onToggleThreatArrow: (Boolean) -> Unit,
    onFlipBoard: () -> Unit,
    onReinstallEngine: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text("Stockfish & Helper Settings", style = MaterialTheme.typography.headlineSmall, color = BrassGold)
            Text("Engine: $engineName", style = MaterialTheme.typography.bodyMedium, color = SlateTextMuted)
            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Speed, contentDescription = null, tint = BrassGold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Engine Depth / Movetime", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
            EngineThinkMode.entries.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { mode ->
                        val active = settings.thinkMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) BrassGold.copy(alpha = 0.22f) else ObsidianSurfaceHigh,
                            border = BorderStroke(1.dp, if (active) BrassGold else ObsidianBorder),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onThinkModeSelected(mode) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontSize = 11.sp,
                                    color = if (active) BrassGold else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            ToggleItem("Opponent Threat Arrow", settings.showOpponentThreatArrow, onToggleThreatArrow)
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))
            ToggleItem("Natural Human Pace Timer", settings.humanTimerEnabled, onToggleHumanTimer)
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))
            ToggleItem("Sound Effects", settings.soundEnabled, onToggleSound)
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))
            ToggleItem("Show Legal Moves", settings.showLegalHints, onToggleLegalHints)
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))
            ToggleItem("Stockfish Eval Badges", settings.showEvalBadges, onToggleEvalBadges)
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))
            ToggleItem("Board Coordinates", settings.showCoordinates, onToggleCoordinates)

            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        onFlipBoard()
                        onDismiss()
                    },
                    border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Flip Board", color = BrassGold)
                }
                OutlinedButton(
                    onClick = onReinstallEngine,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Re-check Engine", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ToggleItem(title: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChanged,
            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = BrassGold)
        )
    }
}

@Composable
private fun HelperGuideDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Chess Helper Guide", style = MaterialTheme.typography.headlineSmall, color = BrassGold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = SlateTextMuted)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "1. Pick your side (White or Black).\n2. Enter your opponent's moves by tapping or dragging their pieces.\n3. Stockfish 18 automatically plays your side, highlights both source and target squares with a Red Block, and draws a cyan arrow for the opponent's expected reply.\n4. Step back with Back (<) to fix any move or tap Undo Pair.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateTextMuted
                )
                Spacer(Modifier.height(14.dp))
                Text("Stockfish Evaluation Badges", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                MoveQuality.entries.forEach { q ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(painter = painterResource(id = q.iconRes), contentDescription = q.label, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(q.label, style = MaterialTheme.typography.labelLarge, color = q.color)
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomReleaseUrlDialog(
    currentUrl: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(currentUrl) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Custom GitHub Release API URL", style = MaterialTheme.typography.titleLarge, color = BrassGold)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Enter an HTTPS GitHub Releases API endpoint containing Stockfish 18 Android assets.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateTextMuted
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextMuted) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(text) },
                        colors = ButtonDefaults.buttonColors(containerColor = BrassGold, contentColor = ObsidianBg)
                    ) {
                        Text("Save & Retry", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun GameOverResultDialog(
    uiState: HelperUiState,
    onPlayAgain: () -> Unit,
    onSwitchSide: () -> Unit,
    onReviewBoard: () -> Unit
) {
    val status = uiState.liveSnapshot.status
    val isStockfishWin = status is GameStatus.Checkmate && status.winner == uiState.stockfishSide
    val isOpponentWin = status is GameStatus.Checkmate && status.winner != uiState.stockfishSide

    val accentColor = when {
        isStockfishWin -> EmeraldAccent
        isOpponentWin -> CrimsonCheck
        else -> BrassGold
    }
    val borderColor = when {
        isStockfishWin -> BrassGold.copy(alpha = 0.85f)
        isOpponentWin -> CrimsonCheck.copy(alpha = 0.85f)
        else -> BrassGold.copy(alpha = 0.65f)
    }

    val headerTitle = when {
        isStockfishWin -> "CHECKMATE — YOU / STOCKFISH WON!"
        isOpponentWin -> "CHECKMATE — BOT LOST (OPPONENT WON)"
        else -> "MATCH DRAWN"
    }

    val subtitleText = when (status) {
        is GameStatus.Checkmate -> {
            if (isStockfishWin) {
                "Stockfish 18 (${uiState.stockfishSide.displayName()}) checkmated Opponent (${uiState.opponentSide.displayName()})."
            } else {
                "Opponent (${uiState.opponentSide.displayName()}) checkmated your side (${uiState.stockfishSide.displayName()})."
            }
        }
        is GameStatus.Stalemate -> "Stalemate — No legal moves"
        is GameStatus.Draw -> status.reason
        else -> ""
    }

    val finalEvalText = when {
        status is GameStatus.Checkmate -> {
            uiState.liveUciEval.mateIn?.let { "#Mate ($it)" } ?: "#Mate"
        }
        uiState.liveUciEval.mateIn != null -> "#M${uiState.liveUciEval.mateIn}"
        uiState.liveUciEval.scoreCp != null -> formatEvalScore(uiState.liveUciEval)
        else -> "0.00"
    }

    Dialog(
        onDismissRequest = onReviewBoard,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.5.dp, borderColor),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = 420.dp)
                .testTag("dialog_game_over")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.5.dp, accentColor.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isStockfishWin -> {
                            Image(
                                painter = painterResource(id = R.drawable.ui_ic_best),
                                contentDescription = "Victory",
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        isOpponentWin -> {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Bot Lost",
                                tint = CrimsonCheck,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        else -> {
                            Image(
                                painter = painterResource(id = R.drawable.ui_draw),
                                contentDescription = "Draw",
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = when {
                        isStockfishWin -> BrassGold
                        isOpponentWin -> CrimsonCheck
                        else -> BrassGold
                    },
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateTextMuted,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(16.dp))

                // Match Summary Box
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianSurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        SummaryStatItem(
                            label = "Total Moves",
                            value = "${uiState.moveHistory.size} plies",
                            modifier = Modifier.weight(1f)
                        )
                        SummaryStatItem(
                            label = "Your Side",
                            value = "${uiState.stockfishSide.displayName()} (Stockfish 18)",
                            modifier = Modifier.weight(1.25f)
                        )
                        SummaryStatItem(
                            label = "Final Eval",
                            value = finalEvalText,
                            valueColor = accentColor,
                            modifier = Modifier.weight(0.85f)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // 3 Action Buttons
                Button(
                    onClick = onPlayAgain,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrassGold,
                        contentColor = ObsidianBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("btn_play_again")
                ) {
                    Text("Play Again (Same Side)", fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onSwitchSide,
                    border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("btn_gameover_switch_side")
                ) {
                    Text("Switch Side / New Game", color = BrassGold, fontWeight = FontWeight.SemiBold)
                }

                Spacer(Modifier.height(4.dp))

                TextButton(
                    onClick = onReviewBoard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("btn_review_board")
                ) {
                    Text("Review Board", color = CyanHint, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SummaryStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SlateTextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = valueColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
