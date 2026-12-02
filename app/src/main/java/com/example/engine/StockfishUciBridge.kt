package com.example.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

data class UciEvalInfo(
    val depth: Int = 0,
    val scoreCp: Int? = null,
    val mateIn: Int? = null,
    val nps: Long = 0L,
    val pv: String = ""
)

data class UciSearchResult(
    val bestMoveUci: String,
    val evalInfo: UciEvalInfo,
    val predictedOpponentReplyUci: String? = null
)

/**
 * Pure Stockfish 18 UCI protocol bridge.
 * Supports:
 * 1) Native JNI C++ pipes (`libstockfish_jni.so`, compiled with 16KB ELF alignment)
 * 2) SELinux-safe packaged executable in `nativeLibraryDir/libstockfish.so`
 * 3) Downloaded read-only binary in `filesDir/stockfish18/` (when permitted by SELinux)
 */
class StockfishUciBridge(private val context: Context) {

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var usingNativeJni = false
    private val commandMutex = Mutex()

    private val _engineName = MutableStateFlow("Stockfish 18")
    val engineName: StateFlow<String> = _engineName.asStateFlow()

    private val _uciLogs = MutableStateFlow<List<String>>(emptyList())
    val uciLogs: StateFlow<List<String>> = _uciLogs.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    // JNI hooks implemented in app/src/main/cpp/stockfish_jni.cpp
    private external fun nativeIsElfExecutable(path: String): Boolean
    private external fun nativeStartProcess(executablePath: String): Int
    private external fun nativeSendCommand(command: String): Boolean
    private external fun nativeReadLine(timeoutMs: Int): String?
    private external fun nativeStopEngine()

    private fun tryLoadNativeJni(): Boolean {
        return runCatching {
            System.loadLibrary("stockfish_jni")
            true
        }.getOrDefault(false)
    }

    suspend fun bootEngine(installed: InstalledEngineFiles): Result<String> = withContext(Dispatchers.IO) {
        commandMutex.withLock {
            shutdownLocked()

            val packagedLib = File(context.applicationInfo.nativeLibraryDir, "libstockfish.so")
            val candidatePaths = listOfNotNull(
                packagedLib.takeIf { it.exists() },
                installed.engineBinary
            )

            if (candidatePaths.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No Stockfish 18 binary installed or packaged.")
                )
            }

            val jniLoaded = tryLoadNativeJni()
            var lastError: Throwable? = null

            for (candidate in candidatePaths) {
                try {
                    if (jniLoaded) {
                        val rc = nativeStartProcess(candidate.absolutePath)
                        if (rc == 0) {
                            usingNativeJni = true
                            val engineId = performUciHandshake(installed)
                            _isReady.value = true
                            return@withContext Result.success(engineId)
                        } else {
                            throw IllegalStateException("JNI fork/exec returned error $rc for ${candidate.name}")
                        }
                    } else {
                        val pb = ProcessBuilder(candidate.absolutePath)
                            .directory(candidate.parentFile)
                            .redirectErrorStream(true)
                        val proc = pb.start()
                        process = proc
                        writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
                        reader = BufferedReader(InputStreamReader(proc.inputStream))
                        usingNativeJni = false
                        val engineId = performUciHandshake(installed)
                        _isReady.value = true
                        return@withContext Result.success(engineId)
                    }
                } catch (t: Throwable) {
                    lastError = t
                    shutdownLocked()
                }
            }

            val detail = lastError?.message ?: "Execution denied"
            val guidance = if (detail.contains("Permission denied", ignoreCase = true) ||
                detail.contains("EACCES", ignoreCase = true) ||
                detail.contains("13")
            ) {
                "Android 15–17 SELinux W^X blocked executing ${installed.engineBinary?.name} from writable app data. " +
                    "Build with Android NDK (16KB-aligned libstockfish_jni.so) or bundle Stockfish in jniLibs/<abi>/libstockfish.so."
            } else {
                "Stockfish 18 UCI boot failed: $detail"
            }
            Result.failure(IllegalStateException(guidance, lastError))
        }
    }

    private fun performUciHandshake(installed: InstalledEngineFiles): String {
        sendLine("uci")
        var idName = "Stockfish 18"
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val line = readLine(250) ?: continue
            appendLog("< $line")
            if (line.startsWith("id name ")) {
                idName = line.removePrefix("id name ").trim()
                _engineName.value = idName
            }
            if (line == "uciok") break
        }

        // Configure external NNUE files if downloaded alongside the engine
        installed.evalFileBig?.let { nnue ->
            sendLine("setoption name EvalFile value ${nnue.absolutePath}")
        }
        installed.evalFileSmall?.let { nnueSmall ->
            sendLine("setoption name EvalFileSmall value ${nnueSmall.absolutePath}")
        }

        sendLine("setoption name Threads value 2")
        sendLine("setoption name Hash value 32")
        sendLine("isready")

        val readyDeadline = System.currentTimeMillis() + 10_000L
        var gotReadyOk = false
        while (System.currentTimeMillis() < readyDeadline) {
            val line = readLine(250) ?: continue
            appendLog("< $line")
            if (line == "readyok") {
                gotReadyOk = true
                break
            }
        }
        if (!gotReadyOk) {
            throw IllegalStateException("Engine did not respond with readyok during UCI handshake")
        }
        return idName
    }

    suspend fun startNewGame() = withContext(Dispatchers.IO) {
        commandMutex.withLock {
            if (!_isReady.value) return@withLock
            sendLine("ucinewgame")
            sendLine("isready")
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                val line = readLine(200) ?: continue
                appendLog("< $line")
                if (line == "readyok") break
            }
        }
    }

    suspend fun findBestMove(
        fen: String,
        goCommand: String,
        onLiveEval: (UciEvalInfo) -> Unit
    ): Result<UciSearchResult> = withContext(Dispatchers.IO) {
        commandMutex.withLock {
            if (!_isReady.value) {
                return@withContext Result.failure(IllegalStateException("Stockfish 18 UCI engine is not ready"))
            }

            try {
                // Pre-search sync barrier: flush any stale info or delayed bestmove from previous turns
                sendLine("stop")
                sendLine("isready")
                val syncDeadline = System.currentTimeMillis() + 3_000L
                while (System.currentTimeMillis() < syncDeadline) {
                    if (!currentCoroutineContext().isActive) {
                        throw CancellationException("Stockfish search cancelled during sync")
                    }
                    val staleLine = readLine(100) ?: continue
                    if (staleLine == "readyok") {
                        appendLog("< $staleLine")
                        break
                    }
                }

                sendLine("position fen $fen")
                sendLine(goCommand)

                var latestEval = UciEvalInfo()
                val deadline = System.currentTimeMillis() + 35_000L
                while (System.currentTimeMillis() < deadline) {
                    if (!currentCoroutineContext().isActive) {
                        drainCancelledSearchLocked()
                        throw CancellationException("Stockfish search cancelled")
                    }
                    val line = readLine(150) ?: continue
                    if (line.startsWith("info ")) {
                        val parsed = parseInfoLine(line)
                        if (parsed != null) {
                            latestEval = if (parsed.pv.isNotBlank()) parsed else parsed.copy(pv = latestEval.pv)
                            onLiveEval(latestEval)
                        }
                    } else if (line.startsWith("bestmove ")) {
                        appendLog("< $line")
                        val token = line.removePrefix("bestmove ").trim().split(Regex("\\s+")).firstOrNull()
                        if (token.isNullOrBlank() || token == "(none)") {
                            return@withContext Result.failure(IllegalStateException("Stockfish returned no legal move"))
                        }
                        val pvTokens = latestEval.pv.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                        val predictedReply = if (pvTokens.size >= 2 && pvTokens[0] == token) {
                            pvTokens[1]
                        } else {
                            null
                        }
                        return@withContext Result.success(
                            UciSearchResult(
                                bestMoveUci = token,
                                evalInfo = latestEval,
                                predictedOpponentReplyUci = predictedReply
                            )
                        )
                    }
                }
                drainCancelledSearchLocked()
                Result.failure(IllegalStateException("Timed out waiting for Stockfish bestmove"))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
    }

    private fun drainCancelledSearchLocked() {
        runCatching {
            sendLine("stop")
            sendLine("isready")
            val drainDeadline = System.currentTimeMillis() + 2_500L
            while (System.currentTimeMillis() < drainDeadline) {
                val line = readLine(100) ?: continue
                if (line.startsWith("bestmove ")) {
                    appendLog("< $line (drained)")
                } else if (line == "readyok") {
                    appendLog("< $line")
                    break
                }
            }
        }
    }

    private fun parseInfoLine(line: String): UciEvalInfo? {
        if (!line.contains("score ")) return null
        val tokens = line.split(Regex("\\s+"))
        var depth = 0
        var cp: Int? = null
        var mate: Int? = null
        var nps = 0L
        var pv = ""

        var i = 0
        while (i < tokens.size) {
            when (tokens[i]) {
                "depth" -> depth = tokens.getOrNull(i + 1)?.toIntOrNull() ?: depth
                "nps" -> nps = tokens.getOrNull(i + 1)?.toLongOrNull() ?: nps
                "score" -> {
                    val kind = tokens.getOrNull(i + 1)
                    val value = tokens.getOrNull(i + 2)?.toIntOrNull()
                    if (kind == "cp") cp = value
                    else if (kind == "mate") mate = value
                }
                "pv" -> {
                    pv = tokens.drop(i + 1).filter { it.isNotBlank() }.joinToString(" ")
                    break
                }
            }
            i++
        }
        return UciEvalInfo(depth = depth, scoreCp = cp, mateIn = mate, nps = nps, pv = pv)
    }

    private fun sendLine(cmd: String) {
        appendLog("> $cmd")
        if (usingNativeJni) {
            check(nativeSendCommand(cmd)) { "Failed writing UCI command to JNI pipe: $cmd" }
        } else {
            val w = writer ?: error("UCI writer not initialized")
            w.write(cmd)
            w.newLine()
            w.flush()
        }
    }

    private fun readLine(timeoutMs: Int): String? {
        return if (usingNativeJni) {
            nativeReadLine(timeoutMs)
        } else {
            val r = reader ?: return null
            if (r.ready()) {
                r.readLine()
            } else {
                Thread.sleep(minOf(timeoutMs.toLong(), 25L))
                if (r.ready()) r.readLine() else null
            }
        }
    }

    private fun appendLog(entry: String) {
        _uciLogs.value = (_uciLogs.value + entry).takeLast(30)
    }

    fun shutdown() {
        shutdownLocked()
    }

    private fun shutdownLocked() {
        _isReady.value = false
        if (usingNativeJni) {
            runCatching { nativeStopEngine() }
            usingNativeJni = false
        }
        runCatching {
            writer?.write("quit\n")
            writer?.flush()
        }
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { process?.destroy() }
        writer = null
        reader = null
        process = null
    }
}
