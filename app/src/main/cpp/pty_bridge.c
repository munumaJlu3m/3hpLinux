#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>

static char **to_c_string_array(JNIEnv *env, jobjectArray array) {
    jsize len = array ? (*env)->GetArrayLength(env, array) : 0;
    char **res = (char **) calloc((size_t) len + 1, sizeof(char *));
    if (!res) return NULL;
    jsize out_idx = 0;
    for (jsize i = 0; i < len; i++) {
        jstring jstr = (jstring) (*env)->GetObjectArrayElement(env, array, i);
        if (jstr) {
            const char *utf = (*env)->GetStringUTFChars(env, jstr, NULL);
            if (utf) {
                char *copy = strdup(utf);
                (*env)->ReleaseStringUTFChars(env, jstr, utf);
                if (!copy) {
                    (*env)->DeleteLocalRef(env, jstr);
                    for (jsize k = 0; k < out_idx; k++) free(res[k]);
                    free(res);
                    return NULL;
                }
                res[out_idx++] = copy;
            }
            (*env)->DeleteLocalRef(env, jstr);
        }
    }
    res[out_idx] = NULL;
    return res;
}

static void free_c_string_array(char **arr) {
    if (!arr) return;
    for (int i = 0; arr[i] != NULL; i++) {
        free(arr[i]);
    }
    free(arr);
}

JNIEXPORT jintArray JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_createSubprocess(
        JNIEnv *env,
        jobject thiz,
        jstring jcmd,
        jstring jcwd,
        jobjectArray jargs,
        jobjectArray jenv,
        jint rows,
        jint cols) {
    (void) thiz;
    const char *cmd = jcmd ? (*env)->GetStringUTFChars(env, jcmd, NULL) : NULL;
    const char *cwd = jcwd ? (*env)->GetStringUTFChars(env, jcwd, NULL) : NULL;
    char **argv = to_c_string_array(env, jargs);
    char **envp = to_c_string_array(env, jenv);

    if (!cmd || !argv || !envp) {
        if (cmd) (*env)->ReleaseStringUTFChars(env, jcmd, cmd);
        if (cwd) (*env)->ReleaseStringUTFChars(env, jcwd, cwd);
        free_c_string_array(argv);
        free_c_string_array(envp);
        return NULL;
    }

    int master_fd = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (master_fd < 0) {
        (*env)->ReleaseStringUTFChars(env, jcmd, cmd);
        if (cwd) (*env)->ReleaseStringUTFChars(env, jcwd, cwd);
        free_c_string_array(argv);
        free_c_string_array(envp);
        return NULL;
    }

    char pts_name[128] = {0};
    if (grantpt(master_fd) != 0 || unlockpt(master_fd) != 0 || ptsname_r(master_fd, pts_name, sizeof(pts_name)) != 0) {
        close(master_fd);
        (*env)->ReleaseStringUTFChars(env, jcmd, cmd);
        if (cwd) (*env)->ReleaseStringUTFChars(env, jcwd, cwd);
        free_c_string_array(argv);
        free_c_string_array(envp);
        return NULL;
    }

    int clamped_rows = rows > 0 ? (rows > 65535 ? 65535 : rows) : 24;
    int clamped_cols = cols > 0 ? (cols > 65535 ? 65535 : cols) : 80;
    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short) clamped_rows;
    ws.ws_col = (unsigned short) clamped_cols;
    ioctl(master_fd, TIOCSWINSZ, &ws);

    pid_t pid = fork();
    if (pid < 0) {
        close(master_fd);
        (*env)->ReleaseStringUTFChars(env, jcmd, cmd);
        if (cwd) (*env)->ReleaseStringUTFChars(env, jcwd, cwd);
        free_c_string_array(argv);
        free_c_string_array(envp);
        return NULL;
    }

    if (pid == 0) {
        close(master_fd);
        sigset_t set;
        sigemptyset(&set);
        sigprocmask(SIG_SETMASK, &set, NULL);
        signal(SIGCHLD, SIG_DFL);
        signal(SIGHUP, SIG_DFL);
        signal(SIGINT, SIG_DFL);
        signal(SIGQUIT, SIG_DFL);
        signal(SIGTERM, SIG_DFL);
        signal(SIGPIPE, SIG_DFL);

        setsid();
        int slave_fd = open(pts_name, O_RDWR);
        if (slave_fd < 0) {
            _exit(126);
        }
        ioctl(slave_fd, TIOCSCTTY, 0);

        struct termios tio;
        if (tcgetattr(slave_fd, &tio) == 0) {
            tio.c_iflag |= IUTF8;
            tcsetattr(slave_fd, TCSANOW, &tio);
        }

        ioctl(slave_fd, TIOCSWINSZ, &ws);
        dup2(slave_fd, STDIN_FILENO);
        dup2(slave_fd, STDOUT_FILENO);
        dup2(slave_fd, STDERR_FILENO);
        if (slave_fd > STDERR_FILENO) {
            close(slave_fd);
        }

        struct rlimit rl;
        int max_fd = 1024;
        if (getrlimit(RLIMIT_NOFILE, &rl) == 0 && rl.rlim_cur > 0) {
            max_fd = rl.rlim_cur > 4096 ? 4096 : (int) rl.rlim_cur;
        }
        for (int fd = 3; fd < max_fd; fd++) {
            close(fd);
        }

        if (cwd && cwd[0] != '\0') {
            chdir(cwd);
        }

        execve(cmd, argv, envp);
        _exit(127);
    }

    (*env)->ReleaseStringUTFChars(env, jcmd, cmd);
    if (cwd) (*env)->ReleaseStringUTFChars(env, jcwd, cwd);
    free_c_string_array(argv);
    free_c_string_array(envp);

    jintArray out = (*env)->NewIntArray(env, 2);
    if (!out) {
        kill(-pid, SIGKILL);
        kill(pid, SIGKILL);
        int st = 0;
        waitpid(pid, &st, 0);
        close(master_fd);
        return NULL;
    }
    jint vals[2] = { (jint) master_fd, (jint) pid };
    (*env)->SetIntArrayRegion(env, out, 0, 2, vals);
    return out;
}

JNIEXPORT void JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_setPtyWindowSize(
        JNIEnv *env,
        jobject thiz,
        jint fd,
        jint rows,
        jint cols) {
    (void) env;
    (void) thiz;
    if (fd < 0) return;
    int clamped_rows = rows > 0 ? (rows > 65535 ? 65535 : rows) : 24;
    int clamped_cols = cols > 0 ? (cols > 65535 ? 65535 : cols) : 80;
    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short) clamped_rows;
    ws.ws_col = (unsigned short) clamped_cols;
    ioctl(fd, TIOCSWINSZ, &ws);
}

JNIEXPORT jint JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_waitForProcess(
        JNIEnv *env,
        jobject thiz,
        jint pid) {
    (void) env;
    (void) thiz;
    if (pid <= 0) return -1;
    int status = 0;
    while (waitpid((pid_t) pid, &status, 0) < 0) {
        if (errno != EINTR) return -1;
    }
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return -1;
}

JNIEXPORT void JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_signalProcessGroup(
        JNIEnv *env,
        jobject thiz,
        jint pid,
        jint sig) {
    (void) env;
    (void) thiz;
    if (pid <= 0) return;
    kill(-pid, sig);
    kill(pid, sig);
}

JNIEXPORT void JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_closeFd(
        JNIEnv *env,
        jobject thiz,
        jint fd) {
    (void) env;
    (void) thiz;
    if (fd >= 0) close(fd);
}

JNIEXPORT jint JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_chmodPath(
        JNIEnv *env,
        jobject thiz,
        jstring jpath,
        jint mode) {
    (void) thiz;
    if (!jpath) return EINVAL;
    const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
    if (!path) return ENOMEM;
    int r = chmod(path, (mode_t) mode);
    int err = r == 0 ? 0 : errno;
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return err;
}

JNIEXPORT jint JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_symlinkPath(
        JNIEnv *env,
        jobject thiz,
        jstring jtarget,
        jstring jlink) {
    (void) thiz;
    if (!jtarget || !jlink) return EINVAL;
    const char *target = (*env)->GetStringUTFChars(env, jtarget, NULL);
    if (!target) return ENOMEM;
    const char *link_path = (*env)->GetStringUTFChars(env, jlink, NULL);
    if (!link_path) {
        (*env)->ReleaseStringUTFChars(env, jtarget, target);
        return ENOMEM;
    }
    unlink(link_path);
    int r = symlink(target, link_path);
    int err = r == 0 ? 0 : errno;
    (*env)->ReleaseStringUTFChars(env, jtarget, target);
    (*env)->ReleaseStringUTFChars(env, jlink, link_path);
    return err;
}

JNIEXPORT jint JNICALL
Java_com_munumaJlu3m_linux3hp_core_PtyBridge_setProcessNice(
        JNIEnv *env,
        jobject thiz,
        jint pid,
        jint niceVal) {
    (void) env;
    (void) thiz;
    if (pid <= 0) return EINVAL;
    if (setpriority(PRIO_PROCESS, (id_t) pid, (int) niceVal) == 0) {
        return 0;
    }
    return errno;
}
