/*
 * Thot: native side of vault folders chosen with the system picker (SAF).
 *
 * Thot's Java code runs in the GraalVM native image, a different VM from the
 * Android (ART) one. The JNIEnv a native method receives belongs to GraalVM, so
 * Android classes are reached by attaching this thread to ART's JavaVM, which
 * Gluon's libsubstrate.so keeps (substrateGetAndroidVM).
 */
#include <jni.h>
#include <dlfcn.h>
#include <string.h>
#include <stdlib.h>
#include <unistd.h>
#include <errno.h>
#include <pthread.h>
#include <android/log.h>

#define TAG "ThotSaf"
#define LOG(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

static JavaVM *art;
static jobject activity;   /* ART global ref to the application context (outlives any activity) */
static pthread_mutex_t init_lock = PTHREAD_MUTEX_INITIALIZER;
static jclass saf;         /* ART global ref to com.thot.android.ThotSaf */

static void *substrate_symbol(const char *name) {
    void *handle = dlopen("libsubstrate.so", RTLD_NOW | RTLD_NOLOAD);
    void *symbol = handle ? dlsym(handle, name) : NULL;
    if (!symbol) symbol = dlsym(RTLD_DEFAULT, name);
    if (!symbol) LOG("symbol %s not found: %s", name, dlerror());
    return symbol;
}

/* Attaches to ART; *attached says whether to detach afterwards. */
static JNIEnv *art_env(int *attached) {
    *attached = 0;
    if (!art) {
        JavaVM *(*getVM)(void) = substrate_symbol("substrateGetAndroidVM");
        if (!getVM || !(art = getVM())) return NULL;
    }
    JNIEnv *env = NULL;
    if ((*art)->GetEnv(art, (void **) &env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*art)->AttachCurrentThread(art, &env, NULL) != JNI_OK) return NULL;
        *attached = 1;
    }
    pthread_mutex_lock(&init_lock);
    if (!saf && (*env)->PushLocalFrame(env, 16) == 0) {
        jobject (*getActivity)(void) = substrate_symbol("substrateGetActivity");
        jclass (*getActivityClass)(void) = substrate_symbol("substrateGetActivityClass");
        jobject current = getActivity ? getActivity() : NULL;
        jclass activityClass = getActivityClass ? getActivityClass() : NULL;
        if (!current || !activityClass) {
            LOG("no activity yet");
            (*env)->PopLocalFrame(env, NULL);
            pthread_mutex_unlock(&init_lock);
            return env; /* saf stays NULL: BEGIN raises "SAF bridge unavailable" */
        }
        jclass contextClass = (*env)->FindClass(env, "android/content/Context");
        jmethodID getApp = (*env)->GetMethodID(env, contextClass, "getApplicationContext", "()Landroid/content/Context;");
        jobject app = (*env)->CallObjectMethod(env, current, getApp);
        if ((*env)->ExceptionCheck(env) || !app) { (*env)->ExceptionClear(env); app = current; }
        jclass classClass = (*env)->FindClass(env, "java/lang/Class");
        jmethodID getLoader = (*env)->GetMethodID(env, classClass, "getClassLoader", "()Ljava/lang/ClassLoader;");
        jobject loader = (*env)->CallObjectMethod(env, activityClass, getLoader);
        jclass loaderClass = (*env)->FindClass(env, "java/lang/ClassLoader");
        jmethodID loadClass = (*env)->GetMethodID(env, loaderClass, "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;");
        jstring name = (*env)->NewStringUTF(env, "com.thot.android.ThotSaf");
        jclass found = (jclass) (*env)->CallObjectMethod(env, loader, loadClass, name);
        if ((*env)->ExceptionCheck(env) || !found) {
            (*env)->ExceptionDescribe(env);
            (*env)->ExceptionClear(env);
        } else {
            activity = (*env)->NewGlobalRef(env, app);
            saf = (jclass) (*env)->NewGlobalRef(env, found);
            LOG("ThotSaf loaded");
        }
        (*env)->PopLocalFrame(env, NULL);
    }
    pthread_mutex_unlock(&init_lock);
    return env;
}

static void art_done(JNIEnv *aenv, int attached) {
    if (aenv) (*aenv)->PopLocalFrame(aenv, NULL);
    if (attached) (*art)->DetachCurrentThread(art);
}

/* Strings cross the two VMs as UTF-16, exact for names with emoji (modified UTF-8 is not). */
static jstring copy_string(JNIEnv *from, JNIEnv *to, jstring s) {
    if (!s) return NULL;
    jsize length = (*from)->GetStringLength(from, s);
    const jchar *chars = (*from)->GetStringChars(from, s, NULL);
    jstring out = (*to)->NewString(to, chars, length);
    (*from)->ReleaseStringChars(from, s, chars);
    return out;
}

/* GraalVM string -> ART string. */
static jstring to_art(JNIEnv *genv, JNIEnv *aenv, jstring s) {
    return copy_string(genv, aenv, s);
}

/* ART string -> GraalVM string. */
static jstring to_graal(JNIEnv *aenv, JNIEnv *genv, jstring s) {
    return copy_string(aenv, genv, s);
}

/* Turns an ART exception into a GraalVM IOException; returns 1 if there was one. */
static int failed(JNIEnv *aenv, JNIEnv *genv) {
    if (!(*aenv)->ExceptionCheck(aenv)) return 0;
    jthrowable error = (*aenv)->ExceptionOccurred(aenv);
    (*aenv)->ExceptionClear(aenv);
    jclass objectClass = (*aenv)->FindClass(aenv, "java/lang/Object");
    jmethodID toString = (*aenv)->GetMethodID(aenv, objectClass, "toString", "()Ljava/lang/String;");
    jstring text = (jstring) (*aenv)->CallObjectMethod(aenv, error, toString);
    const char *chars = text ? (*aenv)->GetStringUTFChars(aenv, text, NULL) : "SAF error";
    (*genv)->ThrowNew(genv, (*genv)->FindClass(genv, "java/io/IOException"), chars);
    if (text) (*aenv)->ReleaseStringUTFChars(aenv, text, chars);
    return 1;
}


/* Every bridge call: an ART env with a local frame (freed by art_done), or an IOException. */
#define BEGIN(fail) int attached; JNIEnv *aenv = art_env(&attached); \
    if (!aenv || !saf || (*aenv)->PushLocalFrame(aenv, 16) != 0) { \
        (*genv)->ThrowNew(genv, (*genv)->FindClass(genv, "java/io/IOException"), "SAF bridge unavailable"); \
        if (attached) (*art)->DetachCurrentThread(art); return fail; }
#define METHOD(name, sig) (*aenv)->GetStaticMethodID(aenv, saf, name, sig)
#define A(s) to_art(genv, aenv, s)
#define CTX "Landroid/content/Context;"
#define STR "Ljava/lang/String;"
#define FN(name) Java_app_thot_ui_platform_SafVaultStorage_##name

/* Ends a call that returns an ART string. */
static jstring string_result(JNIEnv *aenv, JNIEnv *genv, int attached, jstring r) {
    jstring out = failed(aenv, genv) ? NULL : to_graal(aenv, genv, r);
    art_done(aenv, attached);
    return out;
}

JNIEXPORT void JNICALL FN(nPersist)(JNIEnv *genv, jclass c, jstring tree) {
    BEGIN()
    (*aenv)->CallStaticVoidMethod(aenv, saf, METHOD("persist", "(" CTX STR ")V"), activity, A(tree));
    failed(aenv, genv);
    art_done(aenv, attached);
}

JNIEXPORT jboolean JNICALL FN(nHasPermission)(JNIEnv *genv, jclass c, jstring tree) {
    BEGIN(JNI_FALSE)
    jboolean r = (*aenv)->CallStaticBooleanMethod(aenv, saf, METHOD("hasPermission", "(" CTX STR ")Z"), activity, A(tree));
    if (failed(aenv, genv)) r = JNI_FALSE;
    art_done(aenv, attached);
    return r;
}

JNIEXPORT jstring JNICALL FN(nRootId)(JNIEnv *genv, jclass c, jstring tree) {
    BEGIN(NULL)
    jstring r = (*aenv)->CallStaticObjectMethod(aenv, saf, METHOD("rootId", "(" STR ")" STR), A(tree));
    return string_result(aenv, genv, attached, r);
}

JNIEXPORT jstring JNICALL FN(nList)(JNIEnv *genv, jclass c, jstring tree, jstring parent, jstring prefix, jboolean recursive) {
    BEGIN(NULL)
    jstring r = (*aenv)->CallStaticObjectMethod(aenv, saf, METHOD("list", "(" CTX STR STR STR "Z)" STR),
            activity, A(tree), A(parent), A(prefix), recursive);
    return string_result(aenv, genv, attached, r);
}

JNIEXPORT jstring JNICALL FN(nStat)(JNIEnv *genv, jclass c, jstring tree, jstring id) {
    BEGIN(NULL)
    jstring r = (*aenv)->CallStaticObjectMethod(aenv, saf, METHOD("stat", "(" CTX STR STR ")" STR),
            activity, A(tree), A(id));
    return string_result(aenv, genv, attached, r);
}

JNIEXPORT jint JNICALL FN(nOpenFd)(JNIEnv *genv, jclass c, jstring tree, jstring id, jstring mode) {
    BEGIN(-1)
    jint fd = (*aenv)->CallStaticIntMethod(aenv, saf, METHOD("openFd", "(" CTX STR STR STR ")I"),
            activity, A(tree), A(id), A(mode));
    if (failed(aenv, genv)) fd = -1;
    art_done(aenv, attached);
    return fd;
}

JNIEXPORT jstring JNICALL FN(nCreate)(JNIEnv *genv, jclass c, jstring tree, jstring parent, jstring name, jboolean dir) {
    BEGIN(NULL)
    jstring r = (*aenv)->CallStaticObjectMethod(aenv, saf, METHOD("create", "(" CTX STR STR STR "Z)" STR),
            activity, A(tree), A(parent), A(name), dir);
    return string_result(aenv, genv, attached, r);
}

JNIEXPORT jstring JNICALL FN(nRename)(JNIEnv *genv, jclass c, jstring tree, jstring id, jstring name) {
    BEGIN(NULL)
    jstring r = (*aenv)->CallStaticObjectMethod(aenv, saf, METHOD("rename", "(" CTX STR STR STR ")" STR),
            activity, A(tree), A(id), A(name));
    return string_result(aenv, genv, attached, r);
}

JNIEXPORT jstring JNICALL FN(nMove)(JNIEnv *genv, jclass c, jstring tree, jstring id, jstring from, jstring to) {
    BEGIN(NULL)
    jstring r = (*aenv)->CallStaticObjectMethod(aenv, saf, METHOD("move", "(" CTX STR STR STR STR ")" STR),
            activity, A(tree), A(id), A(from), A(to));
    return string_result(aenv, genv, attached, r);
}

JNIEXPORT void JNICALL FN(nDelete)(JNIEnv *genv, jclass c, jstring tree, jstring id) {
    BEGIN()
    (*aenv)->CallStaticVoidMethod(aenv, saf, METHOD("delete", "(" CTX STR STR ")V"), activity, A(tree), A(id));
    failed(aenv, genv);
    art_done(aenv, attached);
}

JNIEXPORT void JNICALL FN(nClose)(JNIEnv *genv, jclass c, jint fd) {
    close(fd);
}

/* Content goes through the descriptor itself: reopening /proc/self/fd/<n> is denied. */
JNIEXPORT jint JNICALL FN(nRead)(JNIEnv *genv, jclass c, jint fd, jbyteArray buffer, jint offset, jint length) {
    jbyte *bytes = (*genv)->GetByteArrayElements(genv, buffer, NULL);
    ssize_t n;
    do { n = read(fd, bytes + offset, (size_t) length); } while (n < 0 && errno == EINTR);
    (*genv)->ReleaseByteArrayElements(genv, buffer, bytes, n > 0 ? 0 : JNI_ABORT);
    if (n < 0) { (*genv)->ThrowNew(genv, (*genv)->FindClass(genv, "java/io/IOException"), strerror(errno)); return -1; }
    return n == 0 ? -1 : (jint) n;
}

JNIEXPORT void JNICALL FN(nWrite)(JNIEnv *genv, jclass c, jint fd, jbyteArray buffer, jint offset, jint length) {
    jbyte *bytes = (*genv)->GetByteArrayElements(genv, buffer, NULL);
    jint done = 0;
    while (done < length) {
        ssize_t n = write(fd, bytes + offset + done, (size_t) (length - done));
        if (n < 0 && errno == EINTR) continue;
        if (n < 0) {
            (*genv)->ReleaseByteArrayElements(genv, buffer, bytes, JNI_ABORT);
            (*genv)->ThrowNew(genv, (*genv)->FindClass(genv, "java/io/IOException"), strerror(errno));
            return;
        }
        done += (jint) n;
    }
    (*genv)->ReleaseByteArrayElements(genv, buffer, bytes, JNI_ABORT);
}
