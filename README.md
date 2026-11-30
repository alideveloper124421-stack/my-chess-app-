# Glitch Chess Helper (Stockfish 18 UCI)

A native Android Chess Helper / Move Assistant built with Jetpack Compose, Kotlin Coroutines, OkHttp, and a 16 KB ELF-aligned C++ JNI bridge (`libstockfish_jni.so`) communicating exclusively with **Stockfish 18** via the Universal Chess Interface (UCI).

## Key Features
- **Zero Custom AI**: Every move calculation and board evaluation comes exclusively from Stockfish 18 over UCI (`uci`, `isready`, `ucinewgame`, `position fen`, `go movetime` / `go depth`, `bestmove`).
- **Hardware Check & GitHub Auto-Installer**: Detects CPU ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and `/proc/cpuinfo` flags (`asimddp`, `neon`, `avx2`, `sse4_1`), fetches matching binaries from `GitHubEngineInstaller.GITHUB_ENGINE_RELEASE_URL`, extracts into `context.filesDir/stockfish18/`, enforces `file.setReadOnly()`, and verifies SHA-256 integrity.
- **Helper Mode Lifecycle**: Choose White or Black; Stockfish plays your chosen color and highlights both `from` and `to` squares with a bold **Red Block** (`#D9FF1744` fill + `#FF0000` border) while you input your opponent's moves.
- **Asset Kit Integration**: Supports `board800x800`, 8 3D-look beveled themes (`tm2_*`), 8 flat themes (`tm_*`), 12 piece PNGs, UI control/evaluation icons (`ic_best`, `ic_good`, `ic_book`, `ic_mistake`, `ic_bad`), and all `SoundPool` audio effects.
- **Android 15–17 Compliance**: `compileSdk = 36`, `targetSdk = 36`, `-Wl,-z,max-page-size=16384` CMake linker flags, HTTPS-only OkHttp downloads, scoped `filesDir` storage, Predictive Back, and edge-to-edge `WindowInsets`.
