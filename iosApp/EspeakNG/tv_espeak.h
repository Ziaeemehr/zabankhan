#ifndef TV_ESPEAK_H
#define TV_ESPEAK_H

#ifdef __cplusplus
extern "C" {
#endif

int tv_espeak_init(const char *data_dir);
const char *tv_espeak_phonemize(const char *utf8);

#ifdef __cplusplus
}
#endif
#endif
