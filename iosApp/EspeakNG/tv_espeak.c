#include "tv_espeak.h"

#include <espeak-ng/speak_lib.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static pthread_mutex_t tv_mutex = PTHREAD_MUTEX_INITIALIZER;
static int tv_initialized;
static _Thread_local char *tv_result;
static _Thread_local size_t tv_capacity;

int tv_espeak_init(const char *data_dir) {
    if (data_dir == NULL) return 0;
    pthread_mutex_lock(&tv_mutex);
    if (!tv_initialized) {
        int result = espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, data_dir, 0);
        tv_initialized = result >= 0 && espeak_SetVoiceByName("fr-fr") == EE_OK;
    }
    int initialized = tv_initialized;
    pthread_mutex_unlock(&tv_mutex);
    return initialized;
}

const char *tv_espeak_phonemize(const char *utf8) {
    if (utf8 == NULL) return "";
    pthread_mutex_lock(&tv_mutex);
    if (!tv_initialized) {
        pthread_mutex_unlock(&tv_mutex);
        return "";
    }

    size_t needed = strlen(utf8) * 8 + 256;
    if (tv_capacity < needed) {
        char *grown = realloc(tv_result, needed);
        if (grown == NULL) {
            pthread_mutex_unlock(&tv_mutex);
            return "";
        }
        tv_result = grown;
        tv_capacity = needed;
    }
    tv_result[0] = '\0';

    const void *cursor = utf8;
    const int phoneme_mode = espeakPHONEMES_IPA | ('_' << 8);
    size_t used = 0;
    int clauses = 0;
    while (cursor != NULL) {
        const char *clause = espeak_TextToPhonemes(&cursor, espeakCHARS_UTF8, phoneme_mode);
        if (clause == NULL) break;
        size_t length = strlen(clause);
        size_t required = used + length + 2;
        if (required > tv_capacity) {
            size_t capacity = required * 2;
            char *grown = realloc(tv_result, capacity);
            if (grown == NULL) break;
            tv_result = grown;
            tv_capacity = capacity;
        }
        if (clauses++ > 0) tv_result[used++] = '\n';
        memcpy(tv_result + used, clause, length);
        used += length;
        tv_result[used] = '\0';
    }
    pthread_mutex_unlock(&tv_mutex);
    return tv_result;
}
