#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "libgopeed.h"

JNIEXPORT jstring JNICALL Java_com_octojet_app_platform_GopeedNative_nativeStart
  (JNIEnv *env, jclass cls, jstring jcfg) {
    const char *cfg = (*env)->GetStringUTFChars(env, jcfg, NULL);
    if (cfg == NULL) return (*env)->NewStringUTF(env, "ERR:oom");
    struct OctoStart_return r = OctoStart((char *)cfg);
    (*env)->ReleaseStringUTFChars(env, jcfg, cfg);
    char buf[512];
    if (r.r0 > 0) {
        snprintf(buf, sizeof(buf), "PORT:%d", r.r0);
        return (*env)->NewStringUTF(env, buf);
    }
    snprintf(buf, sizeof(buf), "ERR:%s", r.r1 ? r.r1 : "start failed");
    if (r.r1) OctoFree(r.r1);
    return (*env)->NewStringUTF(env, buf);
}

JNIEXPORT void JNICALL Java_com_octojet_app_platform_GopeedNative_nativeStop
  (JNIEnv *env, jclass cls) {
    OctoStop();
}

JNIEXPORT jint JNICALL Java_com_octojet_app_platform_GopeedNative_nativeSetEnv
  (JNIEnv *env, jclass cls, jstring jkey, jstring jval) {
    const char *k = (*env)->GetStringUTFChars(env, jkey, NULL);
    const char *v = (*env)->GetStringUTFChars(env, jval, NULL);
    // 必须走 Go 侧的 os.Setenv：C 的 setenv 改不到 Go 缓存的运行时环境
    int rc = OctoSetEnv((char *)k, (char *)v);
    (*env)->ReleaseStringUTFChars(env, jkey, k);
    (*env)->ReleaseStringUTFChars(env, jval, v);
    return rc;
}
