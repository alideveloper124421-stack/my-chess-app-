#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

#include <cstring>
#include <mutex>
#include <string>

#define LOG_TAG "StockfishJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
std::mutex g_engine_mutex;
pid_t g_child_pid = -1;
int g_write_fd = -1;
int g_read_fd = -1;
std::string g_read_buffer;
void* g_dl_handle = nullptr;

void close_pipes_locked() {
    if (g_write_fd >= 0) {
        close(g_write_fd);
        g_write_fd = -1;
    }
    if (g_read_fd >= 0) {
        close(g_read_fd);
        g_read_fd = -1;
    }
    g_read_buffer.clear();
}

void stop_engine_locked() {
    if (g_write_fd >= 0) {
        const char* quit_cmd = "quit\n";
        (void)write(g_write_fd, quit_cmd, strlen(quit_cmd));
    }
    if (g_child_pid > 0) {
        int status = 0;
        pid_t res = waitpid(g_child_pid, &status, WNOHANG);
        if (res == 0) {
            usleep(60000);
            res = waitpid(g_child_pid, &status, WNOHANG);
            if (res == 0) {
                kill(g_child_pid, SIGTERM);
                waitpid(g_child_pid, &status, 0);
            }
        }
        g_child_pid = -1;
    }
    close_pipes_locked();
    if (g_dl_handle != nullptr) {
        dlclose(g_dl_handle);
        g_dl_handle = nullptr;
    }
}
}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_engine_StockfishUciBridge_nativeIsElfExecutable(
    JNIEnv* env,
    jobject /* thiz */,
    jstring path
) {
    const char* c_path = env->GetStringUTFChars(path, nullptr);
    if (!c_path) return JNI_FALSE;
    bool ok = (access(c_path, X_OK) == 0);
    env->ReleaseStringUTFChars(path, c_path);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_engine_StockfishUciBridge_nativeStartProcess(
    JNIEnv* env,
    jobject /* thiz */,
    jstring executablePath
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    stop_engine_locked();

    const char* c_path = env->GetStringUTFChars(executablePath, nullptr);
    if (!c_path) return -EINVAL;
    std::string exe_path(c_path);
    env->ReleaseStringUTFChars(executablePath, c_path);

    int in_pipe[2] = {-1, -1};
    int out_pipe[2] = {-1, -1};
    if (pipe(in_pipe) != 0 || pipe(out_pipe) != 0) {
        int err = errno;
        if (in_pipe[0] >= 0) { close(in_pipe[0]); close(in_pipe[1]); }
        if (out_pipe[0] >= 0) { close(out_pipe[0]); close(out_pipe[1]); }
        return -err;
    }

    pid_t pid = fork();
    if (pid < 0) {
        int err = errno;
        close(in_pipe[0]); close(in_pipe[1]);
        close(out_pipe[0]); close(out_pipe[1]);
        return -err;
    }

    if (pid == 0) {
        // Child process: wire UCI stdin/stdout pipes and execute read-only binary
        dup2(in_pipe[0], STDIN_FILENO);
        dup2(out_pipe[1], STDOUT_FILENO);
        dup2(out_pipe[1], STDERR_FILENO);

        close(in_pipe[0]);
        close(in_pipe[1]);
        close(out_pipe[0]);
        close(out_pipe[1]);

        char* const argv[] = { const_cast<char*>(exe_path.c_str()), nullptr };
        execv(exe_path.c_str(), argv);
        _exit(errno == EACCES ? 126 : 127);
    }

    // Parent process
    close(in_pipe[0]);
    close(out_pipe[1]);

    int flags = fcntl(out_pipe[0], F_GETFL, 0);
    if (flags >= 0) {
        fcntl(out_pipe[0], F_SETFL, flags | O_NONBLOCK);
    }

    g_child_pid = pid;
    g_write_fd = in_pipe[1];
    g_read_fd = out_pipe[0];
    LOGI("Started Stockfish UCI process pid=%d path=%s", pid, exe_path.c_str());
    return 0;
}

JNIEXPORT jboolean JNICALL
Java_com_example_engine_StockfishUciBridge_nativeSendCommand(
    JNIEnv* env,
    jobject /* thiz */,
    jstring command
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (g_write_fd < 0) return JNI_FALSE;

    const char* c_cmd = env->GetStringUTFChars(command, nullptr);
    if (!c_cmd) return JNI_FALSE;
    std::string line(c_cmd);
    env->ReleaseStringUTFChars(command, c_cmd);

    if (line.empty() || line.back() != '\n') {
        line.push_back('\n');
    }

    size_t total = 0;
    while (total < line.size()) {
        ssize_t written = write(g_write_fd, line.data() + total, line.size() - total);
        if (written < 0) {
            if (errno == EINTR) continue;
            LOGE("write failed: %s", strerror(errno));
            return JNI_FALSE;
        }
        total += static_cast<size_t>(written);
    }
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_StockfishUciBridge_nativeReadLine(
    JNIEnv* env,
    jobject /* thiz */,
    jint timeoutMs
) {
    int read_fd = -1;
    {
        std::lock_guard<std::mutex> lock(g_engine_mutex);
        auto nl = g_read_buffer.find('\n');
        if (nl != std::string::npos) {
            std::string line = g_read_buffer.substr(0, nl);
            if (!line.empty() && line.back() == '\r') line.pop_back();
            g_read_buffer.erase(0, nl + 1);
            return env->NewStringUTF(line.c_str());
        }
        read_fd = g_read_fd;
    }

    if (read_fd < 0) return nullptr;

    struct pollfd pfd{};
    pfd.fd = read_fd;
    pfd.events = POLLIN;
    int ready = poll(&pfd, 1, timeoutMs);
    if (ready <= 0) return nullptr;

    char chunk[4096];
    ssize_t n = read(read_fd, chunk, sizeof(chunk));
    if (n <= 0) return nullptr;

    std::lock_guard<std::mutex> lock(g_engine_mutex);
    g_read_buffer.append(chunk, static_cast<size_t>(n));
    auto nl = g_read_buffer.find('\n');
    if (nl != std::string::npos) {
        std::string line = g_read_buffer.substr(0, nl);
        if (!line.empty() && line.back() == '\r') line.pop_back();
        g_read_buffer.erase(0, nl + 1);
        return env->NewStringUTF(line.c_str());
    }
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_example_engine_StockfishUciBridge_nativeStopEngine(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    stop_engine_locked();
}

}  // extern "C"
