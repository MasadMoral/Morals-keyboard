package com.moral.keyboard;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.os.Build;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import java.util.concurrent.Executors;

/**
 * Optional accessibility service whose only job is taking a screenshot for
 * the keyboard's "screenshot to clipboard" button. It does not read screen
 * content or observe typing.
 */
public class ScreenshotService extends AccessibilityService {

    public static volatile ScreenshotService instance;

    public interface Callback {
        void onBitmap(Bitmap bitmap);
        void onError(String message);
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // intentionally ignored
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        if (instance == this) instance = null;
        return super.onUnbind(intent);
    }

    public void capture(final Callback callback) {
        if (Build.VERSION.SDK_INT < 30) {
            callback.onError("Screenshot needs Android 11 or newer");
            return;
        }
        takeScreenshot(Display.DEFAULT_DISPLAY,
                Executors.newSingleThreadExecutor(),
                new TakeScreenshotCallback() {
                    public void onSuccess(ScreenshotResult result) {
                        try {
                            Bitmap hardware = Bitmap.wrapHardwareBuffer(
                                    result.getHardwareBuffer(), result.getColorSpace());
                            Bitmap copy = hardware != null
                                    ? hardware.copy(Bitmap.Config.ARGB_8888, false) : null;
                            result.getHardwareBuffer().close();
                            if (copy != null) callback.onBitmap(copy);
                            else callback.onError("Screenshot came back empty");
                        } catch (Exception e) {
                            callback.onError("Screenshot failed: " + e.getMessage());
                        }
                    }

                    public void onFailure(int errorCode) {
                        callback.onError("Screenshot failed (code " + errorCode + ")");
                    }
                });
    }
}
