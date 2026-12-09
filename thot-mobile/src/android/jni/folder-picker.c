#include <jni.h>
#include <android/log.h>

#define LOG_TAG "ThotFolderPicker"

JNIEXPORT void JNICALL
Java_app_thot_ui_platform_NativeFolderPicker_launch(JNIEnv *env, jclass clazz) {
    jclass mainActivityClass = (*env)->FindClass(env, "com/gluonhq/helloandroid/MainActivity");
    if (mainActivityClass == NULL) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "MainActivity not found");
        return;
    }
    jmethodID getInstance = (*env)->GetStaticMethodID(env, mainActivityClass, "getInstance",
            "()Lcom/gluonhq/helloandroid/MainActivity;");
    if (getInstance == NULL) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "getInstance not found");
        return;
    }
    jobject activity = (*env)->CallStaticObjectMethod(env, mainActivityClass, getInstance);
    if (activity == NULL) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "activity is null");
        return;
    }

    jclass intentClass = (*env)->FindClass(env, "android/content/Intent");
    jmethodID intentCtor = (*env)->GetMethodID(env, intentClass, "<init>", "(Ljava/lang/String;)V");
    jstring action = (*env)->NewStringUTF(env, "android.intent.action.OPEN_DOCUMENT_TREE");
    jobject intent = (*env)->NewObject(env, intentClass, intentCtor, action);

    jmethodID startActivityForResult = (*env)->GetMethodID(env, mainActivityClass,
            "startActivityForResult", "(Landroid/content/Intent;I)V");
    (*env)->CallVoidMethod(env, activity, startActivityForResult, intent, 9001);

    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    }
}

JNIEXPORT void JNICALL
Java_app_thot_ui_platform_AndroidKeyboard_nativeShow(JNIEnv *env, jclass clazz) {
    jclass mainActivityClass = (*env)->FindClass(env, "com/gluonhq/helloandroid/MainActivity");
    if (mainActivityClass == NULL) { (*env)->ExceptionClear(env); return; }
    jmethodID showIME = (*env)->GetStaticMethodID(env, mainActivityClass, "thotShowIME", "()V");
    if (showIME == NULL) { (*env)->ExceptionClear(env); return; }
    (*env)->CallStaticVoidMethod(env, mainActivityClass, showIME);
    if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionDescribe(env); (*env)->ExceptionClear(env); }
}

JNIEXPORT void JNICALL
Java_app_thot_ui_platform_AndroidKeyboard_nativeHide(JNIEnv *env, jclass clazz) {
    jclass mainActivityClass = (*env)->FindClass(env, "com/gluonhq/helloandroid/MainActivity");
    if (mainActivityClass == NULL) { (*env)->ExceptionClear(env); return; }
    jmethodID hideIME = (*env)->GetStaticMethodID(env, mainActivityClass, "thotHideIME", "()V");
    if (hideIME == NULL) { (*env)->ExceptionClear(env); return; }
    (*env)->CallStaticVoidMethod(env, mainActivityClass, hideIME);
    if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionDescribe(env); (*env)->ExceptionClear(env); }
}

JNIEXPORT void JNICALL
Java_app_thot_ui_platform_AndroidPermissions_nativeRequestAllFilesAccess(JNIEnv *env, jclass clazz) {
    jclass mainActivityClass = (*env)->FindClass(env, "com/gluonhq/helloandroid/MainActivity");
    if (mainActivityClass == NULL) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "MainActivity not found for permission intent");
        (*env)->ExceptionClear(env);
        return;
    }
    jmethodID openSettings = (*env)->GetStaticMethodID(env, mainActivityClass,
            "thotOpenAllFilesAccessSettings", "()V");
    if (openSettings == NULL) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "thotOpenAllFilesAccessSettings not found");
        (*env)->ExceptionClear(env);
        return;
    }
    (*env)->CallStaticVoidMethod(env, mainActivityClass, openSettings);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    }
}

JNIEXPORT jboolean JNICALL
Java_app_thot_ui_platform_AndroidPermissions_nativeHasAllFilesAccess(JNIEnv *env, jclass clazz) {
    jclass mainActivityClass = (*env)->FindClass(env, "com/gluonhq/helloandroid/MainActivity");
    if (mainActivityClass == NULL) {
        (*env)->ExceptionClear(env);
        return JNI_FALSE;
    }
    jmethodID hasAccess = (*env)->GetStaticMethodID(env, mainActivityClass,
            "thotHasAllFilesAccess", "()Z");
    if (hasAccess == NULL) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "thotHasAllFilesAccess not found");
        (*env)->ExceptionClear(env);
        return JNI_FALSE;
    }
    jboolean result = (*env)->CallStaticBooleanMethod(env, mainActivityClass, hasAccess);
    if ((*env)->ExceptionCheck(env)) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "thotHasAllFilesAccess threw");
        (*env)->ExceptionClear(env);
        return JNI_FALSE;
    }
    return result;
}
