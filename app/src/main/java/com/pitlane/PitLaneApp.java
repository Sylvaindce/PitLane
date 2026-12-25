package com.pitlane;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.pitlane.obd.ObdSession;

/**
 * Owns the OBD session and closes it as soon as the app leaves the foreground, so an ELM327
 * is never left polling a parked car in the background.
 */
public class PitLaneApp extends Application implements Application.ActivityLifecycleCallbacks {
    private ObdSession session;
    private int startedActivities;

    @Override
    public void onCreate() {
        super.onCreate();
        session = new ObdSession(this, new Handler(Looper.getMainLooper()));
        registerActivityLifecycleCallbacks(this);
    }

    public ObdSession getSession() {
        return session;
    }

    @Override
    public void onActivityStarted(Activity activity) {
        startedActivities++;
    }

    @Override
    public void onActivityStopped(Activity activity) {
        startedActivities--;
        if (startedActivities <= 0) {
            startedActivities = 0;
            session.disconnect();
        }
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
    }

    @Override
    public void onActivityResumed(Activity activity) {
    }

    @Override
    public void onActivityPaused(Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
    }
}
