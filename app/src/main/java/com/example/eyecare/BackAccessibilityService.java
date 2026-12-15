package com.example.eyecare;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

public class BackAccessibilityService extends AccessibilityService {
    private static BackAccessibilityService instance;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 不监听、不读取任何屏幕内容
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
    }

    public static boolean isEnabled() {
        return instance != null;
    }

    public static boolean performGlobalBack() {
        if (instance != null) {
            return instance.performGlobalAction(GLOBAL_ACTION_BACK);
        }
        return false;
    }
}
