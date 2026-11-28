#include <jni.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>
#include <espeak-ng/speak_lib.h>
#include <android/log.h>

static pthread_mutex_t g_mutex = PTHREAD_MUTEX_INITIALIZER;
static int g_initialized;

JNIEXPORT jboolean JNICALL
Java_com_ziaee_zabankhan_speech_tinyvoca_EspeakNative_init(JNIEnv *env, jobject thiz, jstring data_dir) {
    (void)thiz;
    const char *path = (*env)->GetStringUTFChars(env, data_dir, NULL);
    if (!path) return JNI_FALSE;
    pthread_mutex_lock(&g_mutex);
    if (!g_initialized) {
        int result = espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, path, 0);
        int voice = result >= 0 ? espeak_SetVoiceByName("roa/fr") : -99;
        if (!(result >= 0 && voice == EE_OK)) __android_log_print(ANDROID_LOG_WARN, "TinyVoca", "espeak init=%d voice=%d", result, voice);
        g_initialized = result >= 0 && voice == EE_OK;
    }
    int initialized = g_initialized;
    pthread_mutex_unlock(&g_mutex);
    (*env)->ReleaseStringUTFChars(env, data_dir, path);
    return initialized ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_ziaee_zabankhan_speech_tinyvoca_EspeakNative_phonemize(JNIEnv *env, jobject thiz, jstring input) {
    (void)thiz;
    const char *utf8 = (*env)->GetStringUTFChars(env, input, NULL);
    if (!utf8) return NULL;
    pthread_mutex_lock(&g_mutex);
    if (!g_initialized) {
        pthread_mutex_unlock(&g_mutex);
        (*env)->ReleaseStringUTFChars(env, input, utf8);
        return (*env)->NewStringUTF(env, "");
    }
    size_t capacity = strlen(utf8) * 8 + 256;
    char *result = (char *)calloc(capacity, 1);
    if (!result) {
        pthread_mutex_unlock(&g_mutex);
        (*env)->ReleaseStringUTFChars(env, input, utf8);
        return NULL;
    }
    const void *cursor = utf8;
    int phoneme_mode = espeakPHONEMES_IPA | ('_' << 8);
    size_t used = 0;
    int clauses = 0;
    while (cursor != NULL) {
        const char *clause = espeak_TextToPhonemes(&cursor, espeakCHARS_UTF8, phoneme_mode);
        if (!clause) break;
        size_t length = strlen(clause);
        if (used + length + 2 >= capacity) {
            capacity = (used + length + 2) * 2;
            char *grown = (char *)realloc(result, capacity);
            if (!grown) break;
            result = grown;
        }
        if (clauses++ > 0) result[used++] = '\n';
        memcpy(result + used, clause, length);
        used += length;
        result[used] = '\0';
    }
    jstring output = (*env)->NewStringUTF(env, result);
    free(result);
    pthread_mutex_unlock(&g_mutex);
    (*env)->ReleaseStringUTFChars(env, input, utf8);
    return output;
}
