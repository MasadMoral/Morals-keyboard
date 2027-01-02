/* JNI bridge between com.moral.keyboard.TinyAsr and Telegram TinyASR (Apache-2.0). */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

static char g_err[512] = "";

JNIEXPORT jlong JNICALL
Java_com_moral_keyboard_TinyAsr_nativeLoad(JNIEnv *env, jclass cls, jstring asr_path, jstring vad_path) {
    const char *asr = (*env)->GetStringUTFChars(env, asr_path, NULL);
    const char *vad = (*env)->GetStringUTFChars(env, vad_path, NULL);
    g_err[0] = '\0';
    tinyasr_models *m = tinyasr_load_file(asr, vad, g_err, sizeof(g_err));
    if (m) tinyasr_set_threads(m, 2);
    (*env)->ReleaseStringUTFChars(env, asr_path, asr);
    (*env)->ReleaseStringUTFChars(env, vad_path, vad);
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_com_moral_keyboard_TinyAsr_nativeFree(JNIEnv *env, jclass cls, jlong model) {
    tinyasr_free((tinyasr_models *)(intptr_t)model);
}

JNIEXPORT jlong JNICALL
Java_com_moral_keyboard_TinyAsr_nativeSessionNew(JNIEnv *env, jclass cls, jlong model, jstring lang) {
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    g_err[0] = '\0';
    tinyasr_session *s = tinyasr_session_new((tinyasr_models *)(intptr_t)model, l, NULL, 0, 0,
                                             g_err, sizeof(g_err));
    (*env)->ReleaseStringUTFChars(env, lang, l);
    return (jlong)(intptr_t)s;
}

JNIEXPORT jstring JNICALL
Java_com_moral_keyboard_TinyAsr_nativeSessionPush(JNIEnv *env, jclass cls, jlong session, jfloatArray pcm) {
    jsize n = (*env)->GetArrayLength(env, pcm);
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    const char *events = tinyasr_session_push((tinyasr_session *)(intptr_t)session, buf, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);
    return (*env)->NewStringUTF(env, events ? events : "[]");
}

JNIEXPORT jstring JNICALL
Java_com_moral_keyboard_TinyAsr_nativeSessionFinish(JNIEnv *env, jclass cls, jlong session) {
    const char *events = tinyasr_session_finish((tinyasr_session *)(intptr_t)session);
    return (*env)->NewStringUTF(env, events ? events : "[]");
}

JNIEXPORT void JNICALL
Java_com_moral_keyboard_TinyAsr_nativeSessionFree(JNIEnv *env, jclass cls, jlong session) {
    tinyasr_session_free((tinyasr_session *)(intptr_t)session);
}

JNIEXPORT jstring JNICALL
Java_com_moral_keyboard_TinyAsr_nativeLastError(JNIEnv *env, jclass cls) {
    return (*env)->NewStringUTF(env, g_err[0] ? g_err : "unknown error");
}
