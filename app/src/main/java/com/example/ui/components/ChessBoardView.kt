package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.chess.BoardSnapshot
import com.example.chess.BoardTheme
import com.example.chess.ChessBoardRules
import com.example.chess.ChessMove
import com.example.chess.GameStatus
import com.example.chess.MoveHistoryEntry
import com.example.chess.Square
import com.example.ui.theme.BrassGold
import com.example.ui.theme.CrimsonCheck
import com.example.ui.theme.CyanHint
import com.example.ui.theme.MonoFontFamily
import kotlin.math.hypot
import kotlin.math.roundToInt

private val RedBlockFill = Color(0xD9FF1744)
private val RedBlockBorder = Color(0xFFFF0000)

@Composable
fun ChessBoardView(
    snapshot: BoardSnapshot,
    boardTheme: BoardTheme,
    isFlipped: Boolean,
    selectedSquare: Square?,
    legalTargets: List<ChessMove>,
    lastMoveEntry: MoveHistoryEntry?,
    stockfishRedBlockMove: ChessMove?,
    threatArrowMove: ChessMove? = null,
    showCoordinates: Boolean,
    showLegalHints: Boolean,
    showEvalBadges: Boolean,
    interactive: Boolean,
    onSquareTapped: (Square) -> Unit,
    onPieceDragged: (Square, Square) -> Unit,
    modifier: Modifier = Modifier
) {
    val useBoard800Texture = boardTheme.usesBoard800Texture && !isFlipped
    val legalByTarget = remember(legalTargets) { legalTargets.associateBy { it.to.index } }
    val checkKingSquare = remember(snapshot.status, snapshot.board) {
        when (val st = snapshot.status) {
            is GameStatus.Check -> ChessBoardRules.findKing(snapshot.board, st.sideInCheck)
            is GameStatus.Checkmate -> ChessBoardRules.findKing(snapshot.board, st.winner.opposite())
            else -> null
        }
    }

    // Smooth slide animation for the most recently moved piece
    val slideProgress = remember { Animatable(1f) }
    LaunchedEffect(lastMoveEntry?.ply) {
        if (lastMoveEntry != null) {
            slideProgress.snapTo(0f)
            slideProgress.animateTo(1f, animationSpec = tween(durationMillis = 190))
        } else {
            slideProgress.snapTo(1f)
        }
    }

    var dragFromSquare by remember { mutableStateOf<Square?>(null) }
    var dragCurrentOffset by remember { mutableStateOf(Offset.Zero) }
    var dragHoveredSquare by remember { mutableStateOf<Square?>(null) }
    var isDraggingPiece by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(14.dp, RoundedCornerShape(10.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(10.dp))
            .background(boardTheme.borderColor)
            .border(1.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .testTag("chess_board")
    ) {
        val boardPx = constraints.maxWidth.toFloat()
        val borderFraction = if (useBoard800Texture) 15f / 830f else if (showCoordinates) 0.032f else 0.015f
        val borderPx = boardPx * borderFraction
        val gridPx = (boardPx - 2f * borderPx).coerceAtLeast(1f)
        val sqPx = gridPx / 8f
        val density = LocalDensity.current
        val boardDp = with(density) { boardPx.toDp() }
        val borderDp = with(density) { borderPx.toDp() }
        val sqDp = with(density) { sqPx.toDp() }
        val touchSlopPx = with(density) { (if (boardDp < 320.dp) 6.dp else 10.dp).toPx() }

        fun offsetToSquare(pos: Offset): Square? {
            val gx = pos.x - borderPx
            val gy = pos.y - borderPx
            if (gx < 0f || gy < 0f || gx >= gridPx || gy >= gridPx) return null
            val col = (gx / sqPx).toInt().coerceIn(0, 7)
            val row = (gy / sqPx).toInt().coerceIn(0, 7)
            val file = if (isFlipped) 7 - col else col
            val rank = if (isFlipped) row else 7 - row
            return Square.of(file, rank)
        }

        if (useBoard800Texture) {
            Image(
                painter = painterResource(id = R.drawable.board_800x800),
                contentDescription = "Default classic chess board",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(snapshot, isFlipped, interactive, boardPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        val startSq = offsetToSquare(startPos) ?: return@awaitEachGesture

                        val downPiece = snapshot.board[startSq.index]
                        val canDragStart = interactive && downPiece != null && downPiece.color == snapshot.turn
                        var movedPastSlop = false

                        if (canDragStart) {
                            dragFromSquare = startSq
                            dragCurrentOffset = startPos
                            dragHoveredSquare = startSq
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                val endSq = offsetToSquare(change.position)
                                if (movedPastSlop && canDragStart && endSq != null && endSq != startSq) {
                                    onPieceDragged(startSq, endSq)
                                } else {
                                    onSquareTapped(startSq)
                                }
                                dragFromSquare = null
                                dragHoveredSquare = null
                                isDraggingPiece = false
                                break
                            }

                            val dist = hypot(
                                change.position.x - startPos.x,
                                change.position.y - startPos.y
                            )
                            if (canDragStart && dist > touchSlopPx) {
                                movedPastSlop = true
                                isDraggingPiece = true
                                dragCurrentOffset = change.position
                                dragHoveredSquare = offsetToSquare(change.position)
                                change.consume()
                            }
                        }
                    }
                }
        ) {
            // Board tiles, 3D bevels, Red Block highlights, check glow, and legal target dots
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (row in 0..7) {
                    for (col in 0..7) {
                        val file = if (isFlipped) 7 - col else col
                        val rank = if (isFlipped) row else 7 - row
                        val sq = Square.of(file, rank)
                        val isLight = (file + rank) % 2 == 1

                        val left = borderPx + col * sqPx
                        val top = borderPx + row * sqPx
                        val topLeft = Offset(left, top)
                        val cellSize = Size(sqPx, sqPx)

                        if (!useBoard800Texture) {
                            val baseColor = if (isLight) boardTheme.lightSquare else boardTheme.darkSquare
                            drawRect(color = baseColor, topLeft = topLeft, size = cellSize)

                            // 3D beveled tile shading for tm2_* themes
                            if (boardTheme.isBeveled3d) {
                                val bevel = (sqPx * 0.08f).coerceAtLeast(2f)
                                val topBevel = Path().apply {
                                    moveTo(left, top)
                                    lineTo(left + sqPx, top)
                                    lineTo(left + sqPx - bevel, top + bevel)
                                    lineTo(left + bevel, top + bevel)
                                    lineTo(left + bevel, top + sqPx - bevel)
                                    lineTo(left, top + sqPx)
                                    close()
                                }
                                drawPath(topBevel, color = Color.White.copy(alpha = if (isLight) 0.34f else 0.16f))

                                val bottomBevel = Path().apply {
                                    moveTo(left + sqPx, top)
                                    lineTo(left + sqPx, top + sqPx)
                                    lineTo(left, top + sqPx)
                                    lineTo(left + bevel, top + sqPx - bevel)
                                    lineTo(left + sqPx - bevel, top + sqPx - bevel)
                                    lineTo(left + sqPx - bevel, top + bevel)
                                    close()
                                }
                                drawPath(bottomBevel, color = Color.Black.copy(alpha = if (isLight) 0.16f else 0.36f))
                            }
                        }

                        // Subtle highlight for opponent's move
                        if (lastMoveEntry != null &&
                            stockfishRedBlockMove == null &&
                            (lastMoveEntry.move.from == sq || lastMoveEntry.move.to == sq)
                        ) {
                            drawRect(
                                color = BrassGold.copy(alpha = 0.32f),
                                topLeft = topLeft,
                                size = cellSize
                            )
                        }

                        // STOCKFISH MOVE RED BLOCK HIGHLIGHT (#D9FF1744 fill + solid #FF0000 border)
                        if (stockfishRedBlockMove != null &&
                            (stockfishRedBlockMove.from == sq || stockfishRedBlockMove.to == sq)
                        ) {
                            drawRect(
                                color = RedBlockFill,
                                topLeft = topLeft,
                                size = cellSize
                            )
                            val strokeW = (sqPx * 0.085f).coerceAtLeast(3f)
                            drawRect(
                                color = RedBlockBorder,
                                topLeft = Offset(left + strokeW / 2f, top + strokeW / 2f),
                                size = Size(sqPx - strokeW, sqPx - strokeW),
                                style = Stroke(width = strokeW)
                            )
                        }

                        // Selected square ring
                        if (selectedSquare == sq) {
                            drawRect(
                                color = BrassGold.copy(alpha = 0.42f),
                                topLeft = topLeft,
                                size = cellSize
                            )
                            drawRect(
                                color = BrassGold,
                                topLeft = topLeft,
                                size = cellSize,
                                style = Stroke(width = sqPx * 0.06f)
                            )
                        }

                        // Drag hover target
                        if (isDraggingPiece && dragHoveredSquare == sq && legalByTarget.containsKey(sq.index)) {
                            drawRect(
                                color = CyanHint.copy(alpha = 0.34f),
                                topLeft = topLeft,
                                size = cellSize
                            )
                        }

                        // King in check danger glow
                        if (checkKingSquare == sq) {
                            val center = Offset(left + sqPx / 2f, top + sqPx / 2f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        CrimsonCheck.copy(alpha = 0.9f),
                                        CrimsonCheck.copy(alpha = 0.35f),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = sqPx * 0.65f
                                ),
                                radius = sqPx * 0.65f,
                                center = center
                            )
                        }

                        // Legal move indicators when waiting for opponent's move
                        if (showLegalHints && legalByTarget.containsKey(sq.index)) {
                            val center = Offset(left + sqPx / 2f, top + sqPx / 2f)
                            val isCap = snapshot.board[sq.index] != null || legalByTarget[sq.index]?.isEnPassant == true
                            if (isCap) {
                                drawCircle(
                                    color = BrassGold.copy(alpha = 0.9f),
                                    radius = sqPx * 0.43f,
                                    center = center,
                                    style = Stroke(width = sqPx * 0.07f)
                                )
                            } else {
                                drawCircle(
                                    color = Color(0x6B0F172A),
                                    radius = sqPx * 0.16f,
                                    center = center
                                )
                            }
                        }
                    }
                }

                if (!useBoard800Texture) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.5f),
                        topLeft = Offset(borderPx, borderPx),
                        size = Size(gridPx, gridPx),
                        style = Stroke(width = 2f)
                    )
                }
            }

            // Coordinate labels for themed/flipped boards
            if (showCoordinates && !useBoard800Texture) {
                val coordFontSize = if (sqDp < 30.dp) 7.sp else 9.sp
                for (col in 0..7) {
                    val fileChar = ('a' + (if (isFlipped) 7 - col else col)).uppercaseChar().toString()
                    val xOffset = borderDp + sqDp * col
                    Text(
                        text = fileChar,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = coordFontSize,
                        color = boardTheme.coordColor.copy(alpha = 0.85f),
                        modifier = Modifier.offset(
                            x = xOffset + sqDp * 0.42f,
                            y = this@BoxWithConstraints.maxHeight - borderDp
                        )
                    )
                }
                for (row in 0..7) {
                    val rankLabel = (if (isFlipped) row + 1 else 8 - row).toString()
                    val yOffset = borderDp + sqDp * row
                    Text(
                        text = rankLabel,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = coordFontSize,
                        color = boardTheme.coordColor.copy(alpha = 0.85f),
                        modifier = Modifier.offset(x = 2.dp, y = yOffset + sqDp * 0.34f)
                    )
                }
            }

            // Chess Pieces Layer with smooth piece slide animation on latest move
            for (row in 0..7) {
                for (col in 0..7) {
                    val file = if (isFlipped) 7 - col else col
                    val rank = if (isFlipped) row else 7 - row
                    val sq = Square.of(file, rank)
                    val piece = snapshot.board[sq.index] ?: continue
                    if (isDraggingPiece && dragFromSquare == sq) continue

                    val animMove = lastMoveEntry?.move
                    val (drawCol, drawRow) = if (animMove != null && animMove.to == sq && slideProgress.value < 1f) {
                        val fromCol = (if (isFlipped) 7 - animMove.from.file else animMove.from.file).toFloat()
                        val fromRow = (if (isFlipped) animMove.from.rank else 7 - animMove.from.rank).toFloat()
                        val t = slideProgress.value
                        (fromCol + (col - fromCol) * t) to (fromRow + (row - fromRow) * t)
                    } else {
                        col.toFloat() to row.toFloat()
                    }

                    val leftDp = borderDp + sqDp * drawCol
                    val topDp = borderDp + sqDp * drawRow

                    Box(
                        modifier = Modifier
                            .offset(x = leftDp, y = topDp)
                            .size(sqDp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = piece.drawableRes()),
                            contentDescription = "${piece.color.displayName()} ${piece.type.name.lowercase()} on ${sq.algebraic()}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = sqDp * 0.08f, vertical = sqDp * 0.04f)
                        )
                    }
                }
            }

            // Move Quality Badge from Stockfish evaluation
            val quality = lastMoveEntry?.quality
            if (showEvalBadges && quality != null) {
                val destSq = lastMoveEntry.move.to
                val col = if (isFlipped) 7 - destSq.file else destSq.file
                val row = if (isFlipped) destSq.rank else 7 - destSq.rank
                val badgeSize = (sqDp * 0.36f).coerceIn(14.dp, 22.dp)
                val xDp = borderDp + sqDp * (col + 1) - badgeSize * 0.88f
                val yDp = borderDp + sqDp * row - badgeSize * 0.1f

                Image(
                    painter = painterResource(id = quality.iconRes),
                    contentDescription = "Stockfish badge: ${quality.label}",
                    modifier = Modifier
                        .offset(x = xDp, y = yDp)
                        .size(badgeSize)
                        .shadow(4.dp, CircleShape)
                )
            }

            // Opponent Threat Arrow (Stockfish's #1 predicted opponent reply)
            if (threatArrowMove != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("opponent_threat_arrow")
                ) {
                    val fromCol = if (isFlipped) 7 - threatArrowMove.from.file else threatArrowMove.from.file
                    val fromRow = if (isFlipped) threatArrowMove.from.rank else 7 - threatArrowMove.from.rank
                    val toCol = if (isFlipped) 7 - threatArrowMove.to.file else threatArrowMove.to.file
                    val toRow = if (isFlipped) threatArrowMove.to.rank else 7 - threatArrowMove.to.rank

                    val start = Offset(
                        borderPx + (fromCol + 0.5f) * sqPx,
                        borderPx + (fromRow + 0.5f) * sqPx
                    )
                    val end = Offset(
                        borderPx + (toCol + 0.5f) * sqPx,
                        borderPx + (toRow + 0.5f) * sqPx
                    )
                    drawOpponentThreatArrow(start = start, end = end, sqPx = sqPx)
                }
            }

            // Floating lifted piece during drag-and-drop
            val draggedSq = dragFromSquare
            if (isDraggingPiece && draggedSq != null) {
                val draggedPiece = snapshot.board[draggedSq.index]
                if (draggedPiece != null) {
                    val halfSqPx = sqPx / 2f
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (dragCurrentOffset.x - halfSqPx).roundToInt(),
                                    (dragCurrentOffset.y - halfSqPx - sqPx * 0.18f).roundToInt()
                                )
                            }
                            .size(sqDp)
                            .graphicsLayer {
                                scaleX = 1.18f
                                scaleY = 1.18f
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.45f),
                                        Color.Black.copy(alpha = 0.18f),
                                        Color.Transparent
                                    )
                                ),
                                radius = size.minDimension * 0.46f,
                                center = Offset(size.width / 2f, size.height * 0.64f)
                            )
                        }
                        Image(
                            painter = painterResource(id = draggedPiece.drawableRes()),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = sqDp * 0.08f, vertical = sqDp * 0.04f)
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawOpponentThreatArrow(
    start: Offset,
    end: Offset,
    sqPx: Float
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = hypot(dx, dy)
    if (length < 1f) return

    val ux = dx / length
    val uy = dy / length
    val px = -uy
    val py = ux

    val startTrim = sqPx * 0.16f
    val endTrim = sqPx * 0.10f
    val pStart = Offset(start.x + ux * startTrim, start.y + uy * startTrim)
    val pTip = Offset(end.x - ux * endTrim, end.y - uy * endTrim)

    val shaftHalf = (sqPx * 0.075f).coerceAtLeast(2f)
    val headLen = (sqPx * 0.34f).coerceIn(10f, length * 0.45f)
    val headHalf = (sqPx * 0.21f).coerceAtLeast(5.5f)
    val pNeck = Offset(pTip.x - ux * headLen, pTip.y - uy * headLen)

    val arrowPath = Path().apply {
        moveTo(pStart.x + px * shaftHalf, pStart.y + py * shaftHalf)
        lineTo(pNeck.x + px * shaftHalf, pNeck.y + py * shaftHalf)
        lineTo(pNeck.x + px * headHalf, pNeck.y + py * headHalf)
        lineTo(pTip.x, pTip.y)
        lineTo(pNeck.x - px * headHalf, pNeck.y - py * headHalf)
        lineTo(pNeck.x - px * shaftHalf, pNeck.y - py * shaftHalf)
        lineTo(pStart.x - px * shaftHalf, pStart.y - py * shaftHalf)
        close()
    }

    drawPath(
        path = arrowPath,
        color = Color(0xB308111F),
        style = Stroke(width = (sqPx * 0.045f).coerceAtLeast(1.8f))
    )
    drawPath(
        path = arrowPath,
        color = Color(0xD900D4FF)
    )
}
