cmake_minimum_required(VERSION 3.22.1)
project(espeakjni C)

set(ESPEAK_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/espeak-ng)
set(ESPEAK_SRC ${ESPEAK_ROOT}/src)

file(WRITE ${CMAKE_CURRENT_BINARY_DIR}/config.h "#define HAVE_MKSTEMP 1\n#define USE_ASYNC 0\n#define USE_KLATT 0\n#define USE_LIBPCAUDIO 0\n#define USE_LIBSONIC 0\n#define USE_MBROLA 0\n#define USE_SPEECHPLAYER 0\n#define PACKAGE_VERSION \"1.52.0\"\n")

add_library(ucd STATIC
    ${ESPEAK_SRC}/ucd-tools/src/case.c
    ${ESPEAK_SRC}/ucd-tools/src/categories.c
    ${ESPEAK_SRC}/ucd-tools/src/ctype.c
    ${ESPEAK_SRC}/ucd-tools/src/proplist.c
    ${ESPEAK_SRC}/ucd-tools/src/scripts.c
    ${ESPEAK_SRC}/ucd-tools/src/tostring.c)
set_target_properties(ucd PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(ucd PUBLIC ${ESPEAK_SRC}/ucd-tools/src/include)

add_library(espeak-ng STATIC
    ${ESPEAK_SRC}/libespeak-ng/common.c
    ${ESPEAK_SRC}/libespeak-ng/mnemonics.c
    ${ESPEAK_SRC}/libespeak-ng/error.c
    ${ESPEAK_SRC}/libespeak-ng/ieee80.c
    ${ESPEAK_SRC}/libespeak-ng/compiledata.c
    ${ESPEAK_SRC}/libespeak-ng/compiledict.c
    ${ESPEAK_SRC}/libespeak-ng/dictionary.c
    ${ESPEAK_SRC}/libespeak-ng/encoding.c
    ${ESPEAK_SRC}/libespeak-ng/intonation.c
    ${ESPEAK_SRC}/libespeak-ng/langopts.c
    ${ESPEAK_SRC}/libespeak-ng/numbers.c
    ${ESPEAK_SRC}/libespeak-ng/phoneme.c
    ${ESPEAK_SRC}/libespeak-ng/phonemelist.c
    ${ESPEAK_SRC}/libespeak-ng/readclause.c
    ${ESPEAK_SRC}/libespeak-ng/setlengths.c
    ${ESPEAK_SRC}/libespeak-ng/soundicon.c
    ${ESPEAK_SRC}/libespeak-ng/spect.c
    ${ESPEAK_SRC}/libespeak-ng/ssml.c
    ${ESPEAK_SRC}/libespeak-ng/synthdata.c
    ${ESPEAK_SRC}/libespeak-ng/synthesize.c
    ${ESPEAK_SRC}/libespeak-ng/tr_languages.c
    ${ESPEAK_SRC}/libespeak-ng/translate.c
    ${ESPEAK_SRC}/libespeak-ng/translateword.c
    ${ESPEAK_SRC}/libespeak-ng/voices.c
    ${ESPEAK_SRC}/libespeak-ng/wavegen.c
    ${ESPEAK_SRC}/libespeak-ng/speech.c
    ${ESPEAK_SRC}/libespeak-ng/espeak_api.c)
target_include_directories(espeak-ng PUBLIC ${ESPEAK_SRC}/include ${ESPEAK_SRC}/include/compat
    PRIVATE ${CMAKE_CURRENT_BINARY_DIR})
target_compile_definitions(espeak-ng PRIVATE LIBESPEAK_NG_EXPORT=1
    PATH_ESPEAK_DATA="${CMAKE_CURRENT_SOURCE_DIR}/../assets/espeak-ng-data")
target_link_libraries(espeak-ng PUBLIC ucd log m)

add_library(espeakjni SHARED jni.c)
target_include_directories(espeakjni PRIVATE ${ESPEAK_SRC}/include)
target_link_libraries(espeakjni PRIVATE espeak-ng log)
target_link_options(espeakjni PRIVATE "-Wl,-z,max-page-size=16384")
