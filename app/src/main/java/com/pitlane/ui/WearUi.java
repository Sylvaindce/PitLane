package com.pitlane.ui;

import android.app.Activity;
import android.view.View;

/** Full-screen, no action bar, black background: the layout targets 160 dp+ watch screens. */
public final class WearUi {
    private WearUi() {
    }

    @SuppressWarnings("deprecation")
    public static void enterFullscreen(Activity activity) {
        activity.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
}
