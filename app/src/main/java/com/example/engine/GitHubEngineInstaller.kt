package com.example.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

data class HardwareProfile(
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val cpuFlags: Set<String>,
    val hasDotProd: Boolean,
    val hasNeon: Boolean,
    val hasAvx2: Boolean,
    val hasSse41: Boolean,
    val recommendedFlavor: String
)

data class InstalledEngineFiles(
    val engineBinary: File?,
    val evalFileBig: File?,
    val evalFileSmall: File?,
    val sha256: String?,
    val isReadOnlyVerified: Boolean
) {
    val isComplete: Boolean
        get() = engineBinary != null && engineBinary.exists() && engineBinary.length() > 0 && isReadOnlyVerified
}

sealed interface InstallPhase {
    data object CheckingHardware : InstallPhase
    data class QueryingGitHub(val url: String) : InstallPhase
    data class Downloading(
        val assetName: String,
        val bytesRead: Long,
        val totalBytes: Long
    ) : InstallPhase {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Extracting(val assetName: String) : InstallPhase
    data object VerifyingIntegrity : InstallPhase
    data class Ready(val files: InstalledEngineFiles, val releaseTag: String) : InstallPhase
    data class Failed(val message: String) : InstallPhase
}

class GitHubEngineInstaller(private val context: Context) {

    companion object {
        // Swap this constant with your own GitHub Releases API URL if using a custom Stockfish 18 build
        const val GITHUB_ENGINE_RELEASE_URL =
            "https://api.github.com/repos/official-stockfish/Stockfish/releases/latest"
        const val ENGINE_SUBDIR = "stockfish18"
        private const val METADATA_FILE = "install_meta.json"
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun engineDir(): File = File(context.filesDir, ENGINE_SUBDIR).apply { mkdirs() }

    fun detectHardware(): HardwareProfile {
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val primaryAbi = abis.firstOrNull() ?: "arm64-v8a"
        val flags = readCpuFlags()
        val hasDotProd = flags.contains("asimddp") || flags.contains("dotprod")
        val hasNeon = flags.contains("neon") || flags.contains("asimd") || primaryAbi == "arm64-v8a"
        val hasAvx2 = flags.contains("avx2")
        val hasSse41 = flags.contains("sse4_1")

        val flavor = when {
            primaryAbi == "arm64-v8a" && hasDotProd -> "android-armv8-dotprod"
            primaryAbi == "arm64-v8a" -> "android-armv8 / arm64-universal"
            primaryAbi == "armeabi-v7a" && hasNeon -> "android-armv7-neon"
            primaryAbi == "armeabi-v7a" -> "android-armv7"
            primaryAbi == "x86_64" && hasAvx2 -> "x86-64-avx2"
            primaryAbi == "x86_64" && hasSse41 -> "x86-64-sse41-popcnt"
            primaryAbi == "x86_64" -> "x86-64"
            else -> primaryAbi
        }

        return HardwareProfile(
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            cpuFlags = flags,
            hasDotProd = hasDotProd,
            hasNeon = hasNeon,
            hasAvx2 = hasAvx2,
            hasSse41 = hasSse41,
            recommendedFlavor = flavor
        )
    }

    private fun readCpuFlags(): Set<String> {
        return runCatching {
            val file = File("/proc/cpuinfo")
            if (!file.exists()) return emptySet()
            val result = mutableSetOf<String>()
            file.forEachLine { line ->
                val lower = line.lowercase()
                if (lower.startsWith("features") || lower.startsWith("flags")) {
                    val colon = lower.indexOf(':')
                    if (colon >= 0) {
                        lower.substring(colon + 1)
                            .trim()
                            .split(Regex("\\s+"))
                            .filter { it.isNotBlank() }
                            .forEach { result.add(it) }
                    }
                }
            }
            result
        }.getOrDefault(emptySet())
    }

    fun bundledNativeEngineFile(): File? =
        File(context.applicationInfo.nativeLibraryDir, "libstockfish.so")
            .takeIf { it.exists() && it.length() > 1024 }

    fun inspectInstalledFiles(): InstalledEngineFiles {
        val dir = engineDir()
        val files = dir.listFiles()?.toList().orEmpty()
        val nnueFiles = files.filter { it.isFile && it.name.endsWith(".nnue") && it.length() > 1024 }
            .sortedByDescending { it.length() }
        val bigNnue = nnueFiles.firstOrNull()
        val smallNnue = nnueFiles.drop(1).firstOrNull()

        val bundled = bundledNativeEngineFile()
        if (bundled != null) {
            return InstalledEngineFiles(
                engineBinary = bundled,
                evalFileBig = bigNnue,
                evalFileSmall = smallNnue,
                sha256 = runCatching { computeSha256(bundled) }.getOrNull(),
                isReadOnlyVerified = nnueFiles.all { !it.canWrite() }
            )
        }

        val engineBin = files.firstOrNull { f ->
            f.isFile && (f.name.startsWith("stockfish") || f.name == "libstockfish.so") && f.length() > 1024
        }

        val metaFile = File(dir, METADATA_FILE)
        val recordedSha = if (metaFile.exists()) {
            runCatching { JSONObject(metaFile.readText()).optString("sha256", "") }.getOrNull()
        } else null

        val readOnlyOk = engineBin != null && !engineBin.canWrite() &&
            nnueFiles.all { !it.canWrite() }

        return InstalledEngineFiles(
            engineBinary = engineBin,
            evalFileBig = bigNnue,
            evalFileSmall = smallNnue,
            sha256 = recordedSha?.takeIf { it.isNotBlank() },
            isReadOnlyVerified = readOnlyOk
        )
    }

    suspend fun ensureInstalled(
        hardware: HardwareProfile,
        releaseUrlOverride: String? = null,
        forceRedownload: Boolean = false,
        onPhase: (InstallPhase) -> Unit
    ): Result<InstalledEngineFiles> = withContext(Dispatchers.IO) {
        if (!forceRedownload) {
            val bundled = bundledNativeEngineFile()
            val existing = inspectInstalledFiles()
            if (bundled != null && existing.isComplete) {
                onPhase(InstallPhase.Ready(existing, "Bundled APK (nativeLibraryDir)"))
                return@withContext Result.success(existing)
            }
            if (existing.isComplete) {
                val tag = readSavedReleaseTag() ?: "Installed"
                onPhase(InstallPhase.Ready(existing, tag))
                return@withContext Result.success(existing)
            }
        }

        val apiUrl = releaseUrlOverride?.takeIf { it.startsWith("https://") } ?: GITHUB_ENGINE_RELEASE_URL
        onPhase(InstallPhase.QueryingGitHub(apiUrl))

        try {
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "GlitchChess-Android-Helper/1.0")
                .build()

            val jsonText = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub API returned HTTP ${resp.code}")
                }
                resp.body?.string() ?: throw IllegalStateException("Empty GitHub release response")
            }

            val releaseJson = JSONObject(jsonText)
            val tagName = releaseJson.optString("tag_name", "unknown")
            val assetsArray = releaseJson.optJSONArray("assets")
                ?: throw IllegalStateException("No assets found in GitHub release $tagName")

            data class GhAsset(val name: String, val url: String, val size: Long)
            val assets = (0 until assetsArray.length()).map { idx ->
                val obj = assetsArray.getJSONObject(idx)
                GhAsset(
                    name = obj.getString("name"),
                    url = obj.getString("browser_download_url"),
                    size = obj.optLong("size", -1L)
                )
            }

            val selectedAsset = selectBestAsset(assets.map { it.name to it.url }, hardware)
                ?: throw IllegalStateException(
                    "No compatible Stockfish binary found in release $tagName for ABI ${hardware.primaryAbi}"
                )
            val selectedMeta = assets.first { it.name == selectedAsset.first }

            val dir = engineDir()
            dir.listFiles()?.forEach { child ->
                if (child.isFile) {
                    child.setWritable(true)
                    child.delete()
                }
            }

            val archiveFile = File(dir, selectedMeta.name)
            downloadAsset(selectedMeta.url, archiveFile, selectedMeta.size) { read, total ->
                onPhase(InstallPhase.Downloading(selectedMeta.name, read, total))
            }

            onPhase(InstallPhase.Extracting(selectedMeta.name))
            extractPackage(archiveFile, dir)
            archiveFile.delete()

            // Also fetch any standalone .nnue files if provided in custom releases
            assets.filter { it.name.endsWith(".nnue", ignoreCase = true) }.forEach { nnue ->
                val target = File(dir, nnue.name)
                downloadAsset(nnue.url, target, nnue.size) { read, total ->
                    onPhase(InstallPhase.Downloading(nnue.name, read, total))
                }
            }

            onPhase(InstallPhase.VerifyingIntegrity)
            val installedBin = locateAndHardenFiles(dir)
                ?: throw IllegalStateException("Extracted archive did not contain a valid Stockfish executable or library.")

            val sha256 = computeSha256(installedBin)
            File(dir, METADATA_FILE).writeText(
                JSONObject().apply {
                    put("tag", tagName)
                    put("asset", selectedMeta.name)
                    put("sha256", sha256)
                }.toString()
            )

            val resultFiles = inspectInstalledFiles()
            if (!resultFiles.isComplete) {
                throw IllegalStateException("Read-only verification failed for ${installedBin.name}")
            }

            onPhase(InstallPhase.Ready(resultFiles, tagName))
            Result.success(resultFiles)
        } catch (t: Throwable) {
            val msg = t.message ?: "Unknown GitHub installation error"
            onPhase(InstallPhase.Failed(msg))
            Result.failure(t)
        }
    }

    private fun readSavedReleaseTag(): String? {
        val metaFile = File(engineDir(), METADATA_FILE)
        if (!metaFile.exists()) return null
        return runCatching { JSONObject(metaFile.readText()).optString("tag", "") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun selectBestAsset(
        assets: List<Pair<String, String>>,
        hw: HardwareProfile
    ): Pair<String, String>? {
        val candidates = when (hw.primaryAbi) {
            "arm64-v8a" -> listOfNotNull(
                if (hw.hasDotProd) "android-armv8-dotprod" else null,
                "android-arm64-universal",
                "android-armv8",
                "arm64-v8a",
                "android-arm64"
            )
            "armeabi-v7a" -> listOfNotNull(
                if (hw.hasNeon) "android-armv7-neon" else null,
                "android-armv7",
                "armeabi-v7a"
            )
            "x86_64" -> listOfNotNull(
                "android-x86-64",
                "android-x86_64",
                if (hw.hasAvx2) "linux-x86-64-avx2" else null,
                if (hw.hasAvx2) "ubuntu-x86-64-avx2" else null,
                if (hw.hasSse41) "ubuntu-x86-64-sse41-popcnt" else null,
                "linux-x86-64-universal",
                "ubuntu-x86-64"
            )
            else -> listOf("android-arm64-universal", "android-armv8")
        }

        for (needle in candidates) {
            val match = assets.firstOrNull { (name, _) ->
                name.lowercase().contains(needle)
            }
            if (match != null) return match
        }
        return assets.firstOrNull { (name, _) -> name.lowercase().contains("android") }
    }

    private fun downloadAsset(
        url: String,
        dest: File,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit
    ) {
        if (!url.startsWith("https://")) {
            throw SecurityException("Only HTTPS URLs are permitted for engine downloads")
        }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GlitchChess-Android-Helper/1.0")
            .build()

        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Download failed with HTTP ${resp.code}")
            }
            val body = resp.body ?: throw IllegalStateException("Empty download body")
            val total = if (body.contentLength() > 0L) body.contentLength() else expectedSize
            var bytesRead = 0L
            val buffer = ByteArray(32 * 1024)

            body.byteStream().use { input ->
                FileOutputStream(dest).use { out ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        bytesRead += n
                        onProgress(bytesRead, total)
                    }
                    out.flush()
                }
            }
        }
    }

    private fun extractPackage(archive: File, destDir: File) {
        val lower = archive.name.lowercase()
        when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
                GZIPInputStream(BufferedInputStream(FileInputStream(archive))).use { gz ->
                    extractTarStream(gz, destDir)
                }
            }
            lower.endsWith(".tar") -> {
                BufferedInputStream(FileInputStream(archive)).use { tar ->
                    extractTarStream(tar, destDir)
                }
            }
            lower.endsWith(".zip") -> {
                ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val baseName = File(entry.name).name
                            if (baseName.isNotBlank() && !baseName.startsWith(".")) {
                                val outFile = File(destDir, baseName)
                                FileOutputStream(outFile).use { zip.copyTo(it) }
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
            else -> {
                val target = File(destDir, "stockfish")
                if (archive.absolutePath != target.absolutePath) {
                    archive.copyTo(target, overwrite = true)
                }
            }
        }
    }

    private fun extractTarStream(input: InputStream, destDir: File) {
        val header = ByteArray(512)
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val readHeader = readExact(input, header, 512)
            if (readHeader < 512 || header.all { it == 0.toByte() }) break

            val rawName = extractAscii(header, 0, 100)
            val sizeStr = extractAscii(header, 124, 12).trim()
            val fileSize = sizeStr.toLongOrNull(8) ?: 0L
            val typeFlag = header[156].toInt().toChar()

            val isRegularFile = typeFlag == '0' || typeFlag == '\u0000'
            val baseName = File(rawName).name

            if (isRegularFile && fileSize > 0 && baseName.isNotBlank() && !baseName.startsWith(".")) {
                val normalizedName = when {
                    baseName.endsWith(".nnue", ignoreCase = true) -> baseName
                    baseName.endsWith(".so", ignoreCase = true) -> baseName
                    baseName.lowercase().contains("stockfish") -> "stockfish"
                    else -> baseName
                }
                val outFile = File(destDir, normalizedName)
                FileOutputStream(outFile).use { out ->
                    var remaining = fileSize
                    while (remaining > 0) {
                        val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                        val n = input.read(buffer, 0, toRead)
                        if (n <= 0) break
                        out.write(buffer, 0, n)
                        remaining -= n
                    }
                }
            } else {
                skipFully(input, fileSize)
            }

            val padding = ((512 - (fileSize % 512)) % 512)
            if (padding > 0) skipFully(input, padding)
        }
    }

    private fun readExact(input: InputStream, buf: ByteArray, len: Int): Int {
        var total = 0
        while (total < len) {
            val n = input.read(buf, total, len - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun skipFully(input: InputStream, bytes: Long) {
        var rem = bytes
        val sink = ByteArray(4096)
        while (rem > 0) {
            val n = input.read(sink, 0, minOf(rem, sink.size.toLong()).toInt())
            if (n <= 0) break
            rem -= n
        }
    }

    private fun extractAscii(bytes: ByteArray, offset: Int, len: Int): String {
        val end = (offset until offset + len).firstOrNull { bytes[it] == 0.toByte() } ?: (offset + len)
        return String(bytes, offset, end - offset, Charsets.US_ASCII)
    }

    private fun locateAndHardenFiles(dir: File): File? {
        val files = dir.listFiles()?.filter { it.isFile && it.name != METADATA_FILE }.orEmpty()
        var primaryEngine: File? = null

        for (file in files) {
            if (file.name.endsWith(".nnue", ignoreCase = true)) {
                file.setReadOnly()
                continue
            }
            if (isElfBinary(file) || file.name.startsWith("stockfish") || file.name.endsWith(".so")) {
                file.setExecutable(true, true)
                file.setReadOnly()
                if (primaryEngine == null || file.length() > primaryEngine.length()) {
                    primaryEngine = file
                }
            }
        }
        return primaryEngine
    }

    private fun isElfBinary(file: File): Boolean {
        if (file.length() < 4) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val magic = ByteArray(4)
                fis.read(magic) == 4 &&
                    magic[0] == 0x7F.toByte() &&
                    magic[1] == 'E'.code.toByte() &&
                    magic[2] == 'L'.code.toByte() &&
                    magic[3] == 'F'.code.toByte()
            }
        }.getOrDefault(false)
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
