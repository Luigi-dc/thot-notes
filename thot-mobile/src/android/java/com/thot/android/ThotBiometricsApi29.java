package com.thot.android;

import android.content.Context;
import android.hardware.biometrics.BiometricManager;

/**
 * API 29+ availability probe, loaded reflectively so the API 28 path never
 * resolves the BiometricManager class.
 */
public final class ThotBiometricsApi29 {

    private ThotBiometricsApi29() {}

    public static String availability(Context context) {
        BiometricManager manager = context.getSystemService(BiometricManager.class);
        if (manager == null) return "unavailable";
        int result = manager.canAuthenticate();
        if (result == BiometricManager.BIOMETRIC_SUCCESS) return "available";
        if (result == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) return "no_hardware";
        if (result == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) return "not_enrolled";
        return "unavailable";
    }
}
