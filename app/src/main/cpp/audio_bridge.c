#include <aaudio/AAudio.h>
#include <jni.h>
#include <pthread.h>
#include <stdint.h>

static pthread_mutex_t g_audio_lock = PTHREAD_MUTEX_INITIALIZER;
static AAudioStream *g_stream = NULL;

static aaudio_result_t open_stream_locked(
        int32_t sample_rate,
        int32_t channels,
        aaudio_performance_mode_t perf_mode) {
    AAudioStreamBuilder *builder = NULL;
    aaudio_result_t res = AAudio_createStreamBuilder(&builder);
    if (res != AAUDIO_OK || !builder) return res;

    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
    AAudioStreamBuilder_setSampleRate(builder, sample_rate);
    AAudioStreamBuilder_setChannelCount(builder, channels);
    AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_SHARED);
    AAudioStreamBuilder_setPerformanceMode(builder, perf_mode);

    res = AAudioStreamBuilder_openStream(builder, &g_stream);
    AAudioStreamBuilder_delete(builder);
    return res;
}

static void close_stream_locked(void) {
    if (g_stream) {
        AAudioStream_requestStop(g_stream);
        AAudioStream_close(g_stream);
        g_stream = NULL;
    }
}

JNIEXPORT jboolean JNICALL
Java_com_munumaJlu3m_linux3hp_core_AudioBridge_open(
        JNIEnv *env,
        jobject thiz,
        jint sample_rate,
        jint channels) {
    (void) env;
    (void) thiz;
    pthread_mutex_lock(&g_audio_lock);
    close_stream_locked();

    int32_t rate = sample_rate > 0 ? sample_rate : 48000;
    int32_t ch = (channels == 1 || channels == 2) ? channels : 2;
    aaudio_result_t res = open_stream_locked(rate, ch, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    if (res != AAUDIO_OK || !g_stream) {
        res = open_stream_locked(rate, ch, AAUDIO_PERFORMANCE_MODE_NONE);
    }
    if (res != AAUDIO_OK || !g_stream) {
        g_stream = NULL;
        pthread_mutex_unlock(&g_audio_lock);
        return JNI_FALSE;
    }
    res = AAudioStream_requestStart(g_stream);
    if (res != AAUDIO_OK) {
        close_stream_locked();
        pthread_mutex_unlock(&g_audio_lock);
        return JNI_FALSE;
    }
    pthread_mutex_unlock(&g_audio_lock);
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_munumaJlu3m_linux3hp_core_AudioBridge_writePcm(
        JNIEnv *env,
        jobject thiz,
        jbyteArray data,
        jint byte_length,
        jint channels) {
    (void) thiz;
    if (!data || byte_length <= 0) return -1;
    jsize arr_len = (*env)->GetArrayLength(env, data);
    if (byte_length > arr_len) {
        byte_length = arr_len;
    }
    int32_t ch = (channels == 1 || channels == 2) ? channels : 2;
    int32_t frames = byte_length / (ch * 2);
    if (frames <= 0) return 0;

    jbyte *ptr = (*env)->GetByteArrayElements(env, data, NULL);
    if (!ptr) return -1;

    pthread_mutex_lock(&g_audio_lock);
    aaudio_result_t written = -1;
    if (g_stream) {
        written = AAudioStream_write(g_stream, ptr, frames, 50000000LL);
    }
    pthread_mutex_unlock(&g_audio_lock);

    (*env)->ReleaseByteArrayElements(env, data, ptr, JNI_ABORT);
    return (jint) written;
}

JNIEXPORT void JNICALL
Java_com_munumaJlu3m_linux3hp_core_AudioBridge_close(
        JNIEnv *env,
        jobject thiz) {
    (void) env;
    (void) thiz;
    pthread_mutex_lock(&g_audio_lock);
    close_stream_locked();
    pthread_mutex_unlock(&g_audio_lock);
}
