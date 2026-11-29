#include <jni.h>

#include <vector>

#include "smartscan.h"

#define JNI(ret, name) extern "C" JNIEXPORT ret JNICALL Java_com_smartscan_print_Native_##name

static jbyteArray toJava(JNIEnv* env, uint8_t* buf, int len) {
    if (!buf) return nullptr;
    jbyteArray arr = env->NewByteArray(len);
    if (arr) env->SetByteArrayRegion(arr, 0, len, reinterpret_cast<const jbyte*>(buf));
    ss_free(buf);
    return arr;
}

// info[0]=recommended mode, info[1]=applied mode, info[2]=width, info[3]=height
JNI(jlong, process)(JNIEnv* env, jclass, jbyteArray data, jint mode, jint crop, jint rot,
                    jintArray info) {
    if (!data) return 0;
    jsize len = env->GetArrayLength(data);
    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return 0;
    int rec = 0;
    SSPage* p = ss_process(reinterpret_cast<const uint8_t*>(bytes), len, mode, crop, rot, &rec);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    if (!p) return 0;
    if (info && env->GetArrayLength(info) >= 4) {
        jint v[4] = {rec, ss_page_mode(p), ss_page_width(p), ss_page_height(p)};
        env->SetIntArrayRegion(info, 0, 4, v);
    }
    return reinterpret_cast<jlong>(p);
}

JNI(jbyteArray, encode)(JNIEnv* env, jclass, jlong handle, jint fmt, jint quality, jint maxSide) {
    int len = 0;
    uint8_t* buf = ss_page_encode(reinterpret_cast<SSPage*>(handle), fmt, quality, maxSide, &len);
    return toJava(env, buf, len);
}

JNI(void, free)(JNIEnv*, jclass, jlong handle) { ss_page_free(reinterpret_cast<SSPage*>(handle)); }

JNI(jbyteArray, buildPdf)(JNIEnv* env, jclass, jlongArray handles, jdouble paperW, jdouble paperH,
                          jdouble margin, jint quality) {
    jsize n = env->GetArrayLength(handles);
    std::vector<jlong> h(n);
    env->GetLongArrayRegion(handles, 0, n, h.data());
    std::vector<SSPage*> pages(n);
    for (jsize i = 0; i < n; ++i) pages[i] = reinterpret_cast<SSPage*>(h[i]);
    int len = 0;
    uint8_t* buf = ss_build_pdf(pages.data(), n, paperW, paperH, margin, quality, &len);
    return toJava(env, buf, len);
}
