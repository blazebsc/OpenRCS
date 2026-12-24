// SPDX-License-Identifier: GPL-3.0-only
//
// Narrow JNI bridge over rust-rcs-client: lifecycle, autoconfig, text
// send/receive. Patterns follow RustyRcs (GlobalRef callback contexts,
// JavaVM attach on worker threads); scope is deliberately smaller than the
// demo (no conference/FT/chatbot surface yet).
//
// Threading: Rust invokes callbacks on Tokio worker threads. ensure_jni_env
// attaches them; contexts hold GlobalRefs released by the *_release fns.

#include <jni.h>
#include <string>
#include <android/log.h>
#include <pthread.h>

extern "C" {
#include "librust_rcs_client.h"
}

#define LOG_TAG "openrcs-rcs"

static JavaVM *g_vm = nullptr;
static pthread_key_t g_env_key;
static pthread_once_t g_env_key_once = PTHREAD_ONCE_INIT;

struct StateContext {
    jobject listener;
    jmethodID onState;
};

struct MessageContext {
    jobject listener;
    jmethodID onMessage;
};

struct ConfigContext {
    jobject listener;
    jmethodID onProgress;
    jmethodID onResult;
};

struct SendContext {
    jobject listener;
    jmethodID onResult;
};

static void env_destructor(void *obj) {
    auto *env = static_cast<JNIEnv *>(obj);
    if (env) {
        g_vm->DetachCurrentThread();
    }
}

static void make_env_key() {
    pthread_key_create(&g_env_key, env_destructor);
}

static JNIEnv *ensure_env() {
    pthread_once(&g_env_key_once, make_env_key);
    void *ptr = pthread_getspecific(g_env_key);
    if (ptr) {
        return static_cast<JNIEnv *>(ptr);
    }
    JNIEnv *env = nullptr;
    if (g_vm->GetEnv((void **)&env, JNI_VERSION_1_6) == JNI_OK) {
        return env;
    }
    if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
        pthread_setspecific(g_env_key, env);
        return env;
    }
    return nullptr;
}

static void state_cb(int state, void *context) {
    auto *ctx = reinterpret_cast<StateContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (env) {
        env->CallVoidMethod(ctx->listener, ctx->onState, state);
    }
}

void state_change_callback_context_release(void *context) {
    auto *ctx = reinterpret_cast<StateContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (env) {
        env->DeleteGlobalRef(ctx->listener);
    }
    free(ctx);
}

static void message_cb(int service_type, struct rcs_messaging_session *session,
        const char *contact_uri, const char *content_type, const char *content_body,
        const char *imdn_message_id, const char *cpim_date, const char *cpim_from, void *context) {
    auto *ctx = reinterpret_cast<MessageContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (!env) {
        return;
    }
    jstring uri = contact_uri ? env->NewStringUTF(contact_uri) : nullptr;
    jstring ctype = content_type ? env->NewStringUTF(content_type) : nullptr;
    jstring cbody = content_body ? env->NewStringUTF(content_body) : nullptr;
    jstring mid = imdn_message_id ? env->NewStringUTF(imdn_message_id) : nullptr;
    jstring date = cpim_date ? env->NewStringUTF(cpim_date) : nullptr;
    // session handle is intentionally not retained: narrow v1 reports content only.
    env->CallVoidMethod(ctx->listener, ctx->onMessage, service_type, uri, ctype, cbody, mid, date);
    if (uri) {
        env->DeleteLocalRef(uri);
    }
    if (ctype) {
        env->DeleteLocalRef(ctype);
    }
    if (cbody) {
        env->DeleteLocalRef(cbody);
    }
    if (mid) {
        env->DeleteLocalRef(mid);
    }
    if (date) {
        env->DeleteLocalRef(date);
    }
}

void message_callback_context_release(void *context) {
    auto *ctx = reinterpret_cast<MessageContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (env) {
        env->DeleteGlobalRef(ctx->listener);
    }
    free(ctx);
}

void multi_conference_v1_invite_handler_context_release(void *context) {
    free(context); // narrow v1: invites are ignored, receiver is freed by Rust.
}

static void config_progress_cb(int status, void *context) {
    auto *ctx = reinterpret_cast<ConfigContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (env) {
        env->CallVoidMethod(ctx->listener, ctx->onProgress, status);
    }
}

static void config_result_cb(int status, const char *ims, const char *rcs, const char *extra, void *context) {
    auto *ctx = reinterpret_cast<ConfigContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (!env) {
        return;
    }
    jstring imsCfg = ims ? env->NewStringUTF(ims) : nullptr;
    jstring rcsCfg = rcs ? env->NewStringUTF(rcs) : nullptr;
    env->CallVoidMethod(ctx->listener, ctx->onResult, status, imsCfg, rcsCfg);
    if (imsCfg) {
        env->DeleteLocalRef(imsCfg);
    }
    if (rcsCfg) {
        env->DeleteLocalRef(rcsCfg);
    }
}

void auto_config_callback_context_release(void *context) {
    auto *ctx = reinterpret_cast<ConfigContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (env) {
        env->DeleteGlobalRef(ctx->listener);
    }
    free(ctx);
}

static void send_result_cb(uint16_t status, const char *reason, void *context) {
    auto *ctx = reinterpret_cast<SendContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (!env) {
        return;
    }
    jstring reasonStr = reason ? env->NewStringUTF(reason) : nullptr;
    env->CallVoidMethod(ctx->listener, ctx->onResult, (jint) status, reasonStr);
    if (reasonStr) {
        env->DeleteLocalRef(reasonStr);
    }
    env->DeleteGlobalRef(ctx->listener);
    free(ctx);
}

void message_result_callback_context_release(void *context) {
    // One-shot send contexts are released in send_result_cb; this covers leaks.
    auto *ctx = reinterpret_cast<SendContext *>(context);
    if (!ctx) {
        return;
    }
    JNIEnv *env = ensure_env();
    if (env) {
        env->DeleteGlobalRef(ctx->listener);
    }
    free(ctx);
}

struct ClientHandle {
    struct rcs_client *client;
};

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *jvm, void *) {
    g_vm = jvm;
    return JNI_VERSION_1_6;
}

static jlong toHandle(struct rcs_client *client) {
    auto *handle = static_cast<ClientHandle *>(calloc(1, sizeof(ClientHandle)));
    handle->client = client;
    return reinterpret_cast<jlong>(handle);
}

static ClientHandle *fromHandle(jlong handle) {
    return reinterpret_cast<ClientHandle *>(handle);
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_openrcs_messenger_rcs_NativeRcsDriver_nativeCreate(JNIEnv *env, jclass,
        jint subId, jint mcc, jint mnc, jstring imsi, jstring imei, jstring msisdn,
        jstring dir, jobject listener) {
    jclass listenerClass = env->GetObjectClass(listener);
    auto *stateCtx = static_cast<StateContext *>(calloc(1, sizeof(StateContext)));
    stateCtx->listener = env->NewGlobalRef(listener);
    stateCtx->onState = env->GetMethodID(listenerClass, "onStateChanged", "(I)V");

    auto *msgCtx = static_cast<MessageContext *>(calloc(1, sizeof(MessageContext)));
    msgCtx->listener = env->NewGlobalRef(listener);
    msgCtx->onMessage = env->GetMethodID(listenerClass, "onRcsMessage",
            "(ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V");

    const char *utfImsi = env->GetStringUTFChars(imsi, nullptr);
    const char *utfImei = env->GetStringUTFChars(imei, nullptr);
    const char *utfMsisdn = msisdn ? env->GetStringUTFChars(msisdn, nullptr) : nullptr;
    const char *utfDir = env->GetStringUTFChars(dir, nullptr);

    // Narrow v1 ignores conference invites (null handler is not allowed by the
    // ABI, so multi_conference_v1_invite_handler_context_release frees them).
    struct rcs_client *client = new_rcs_client(nullptr, subId, (uint16_t) mcc, (uint16_t) mnc,
            utfImsi, utfImei, utfMsisdn, utfDir,
            state_cb, stateCtx, message_cb, msgCtx, nullptr, nullptr);

    env->ReleaseStringUTFChars(imsi, utfImsi);
    env->ReleaseStringUTFChars(imei, utfImei);
    if (utfMsisdn) {
        env->ReleaseStringUTFChars(msisdn, utfMsisdn);
    }
    env->ReleaseStringUTFChars(dir, utfDir);
    return client ? toHandle(client) : 0;
}

extern "C" JNIEXPORT void JNICALL
Java_org_openrcs_messenger_rcs_NativeRcsDriver_nativeStartConfig(JNIEnv *env, jclass,
        jlong handle, jobject listener) {
    ClientHandle *h = fromHandle(handle);
    if (!h) {
        return;
    }
    jclass listenerClass = env->GetObjectClass(listener);
    auto *ctx = static_cast<ConfigContext *>(calloc(1, sizeof(ConfigContext)));
    ctx->listener = env->NewGlobalRef(listener);
    ctx->onProgress = env->GetMethodID(listenerClass, "onConfigProgress", "(I)V");
    ctx->onResult = env->GetMethodID(listenerClass, "onConfigResult",
            "(ILjava/lang/String;Ljava/lang/String;)V");
    rcs_client_start_config(nullptr, h->client, config_progress_cb, config_result_cb, ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_org_openrcs_messenger_rcs_NativeRcsDriver_nativeInputOtp(JNIEnv *env, jclass,
        jlong handle, jstring otp) {
    ClientHandle *h = fromHandle(handle);
    if (!h) {
        return;
    }
    const char *utfOtp = env->GetStringUTFChars(otp, nullptr);
    rcs_client_input_otp(nullptr, h->client, utfOtp);
    env->ReleaseStringUTFChars(otp, utfOtp);
}

extern "C" JNIEXPORT void JNICALL
Java_org_openrcs_messenger_rcs_NativeRcsDriver_nativeSetup(JNIEnv *env, jclass,
        jlong handle, jstring imsConfig, jstring rcsConfig) {
    ClientHandle *h = fromHandle(handle);
    if (!h) {
        return;
    }
    const char *utfIms = env->GetStringUTFChars(imsConfig, nullptr);
    const char *utfRcs = env->GetStringUTFChars(rcsConfig, nullptr);
    rcs_client_setup(nullptr, h->client, utfIms, utfRcs);
    env->ReleaseStringUTFChars(imsConfig, utfIms);
    env->ReleaseStringUTFChars(rcsConfig, utfRcs);
}

extern "C" JNIEXPORT void JNICALL
Java_org_openrcs_messenger_rcs_NativeRcsDriver_nativeConnect(JNIEnv *, jclass, jlong handle) {
    ClientHandle *h = fromHandle(handle);
    if (h) {
        rcs_client_connect(nullptr, h->client);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_openrcs_messenger_rcs_NativeRcsDriver_nativeDisconnect(JNIEnv *, jclass, jlong handle) {
    ClientHandle *h = fromHandle(handle);
    if (h) {
        rcs_client_disconnect(nullptr, h->client);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_openrcs_messenger_rcs_NativeRcsDriver_nativeSendMessage(JNIEnv *env, jclass,
        jlong handle, jstring content, jstring recipient, jobject listener) {
    ClientHandle *h = fromHandle(handle);
    if (!h) {
        return;
    }
    jclass listenerClass = env->GetObjectClass(listener);
    auto *ctx = static_cast<SendContext *>(calloc(1, sizeof(SendContext)));
    ctx->listener = env->NewGlobalRef(listener);
    ctx->onResult = env->GetMethodID(listenerClass, "onSendResult", "(ILjava/lang/String;)V");
    const char *utfContent = env->GetStringUTFChars(content, nullptr);
    const char *utfRecipient = env->GetStringUTFChars(recipient, nullptr);
    rcs_client_send_message(nullptr, h->client, "text/plain", utfContent, utfRecipient,
            recipient_type_contact, send_result_cb, ctx);
    env->ReleaseStringUTFChars(content, utfContent);
    env->ReleaseStringUTFChars(recipient, utfRecipient);
}
