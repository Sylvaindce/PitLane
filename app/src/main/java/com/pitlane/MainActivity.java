package com.pitlane;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.pitlane.model.DemoDrive;
import com.pitlane.model.VehicleData;
import com.pitlane.obd.ObdSession;
import com.pitlane.ui.DashboardView;
import com.pitlane.ui.WearUi;

import java.util.ArrayList;
import java.util.List;

/** Standalone watch dashboard: connects straight to a paired ELM327 and shows live data. */
public class MainActivity extends Activity implements ObdSession.Listener, DashboardView.OnDashboardListener {
    private static final String PREFS = "pitlane";
    private static final String KEY_MAC = "adapter_mac";
    private static final String KEY_NAME = "adapter_name";
    private static final String KEY_MPH = "unit_mph";
    private static final String STATE_DEMO = "demo";
    private static final String STATE_PAGE = "page";

    private static final int ACTION_OPEN_DEVICES = 0;
    private static final int ACTION_CONNECT_SAVED = 1;
    private static final int ACTION_CANCEL = 2;

    private static final int MENU_DIAGNOSTICS = 0;
    private static final int MENU_CHANGE_ADAPTER = 1;
    private static final int MENU_TOGGLE_UNITS = 2;
    private static final int MENU_TOGGLE_DEMO = 3;
    private static final int MENU_DISCONNECT = 4;

    private static final long STALE_AFTER_MS = 3000L;
    private static final long DATA_PUBLISH_MS = 100L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private DashboardView dashboard;
    private View connectPanel;
    private View secondaryRow;
    private TextView panelTitle;
    private TextView panelStatus;
    private Button buttonPrimary;
    private Button buttonSecondary;
    private Button buttonDemo;

    private ObdSession session;
    private SharedPreferences prefs;
    private boolean demoMode;
    private boolean dashboardVisible;
    private boolean unitsMph;
    private int primaryAction = ACTION_OPEN_DEVICES;
    private long lastDataAt;
    private long demoStart;

    private final Runnable demoTicker = new Runnable() {
        @Override
        public void run() {
            if (!demoMode) {
                return;
            }
            dashboard.setData(DemoDrive.frame(SystemClock.elapsedRealtime() - demoStart));
            handler.postDelayed(this, DATA_PUBLISH_MS);
        }
    };

    private final Runnable staleCheck = new Runnable() {
        @Override
        public void run() {
            if (!demoMode && dashboardVisible) {
                dashboard.setStale(SystemClock.elapsedRealtime() - lastDataAt > STALE_AFTER_MS);
            }
            handler.postDelayed(this, 500L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WearUi.enterFullscreen(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        unitsMph = prefs.getBoolean(KEY_MPH, false);
        if (savedInstanceState != null) {
            demoMode = savedInstanceState.getBoolean(STATE_DEMO, false);
        }
        setContentView(R.layout.activity_main);

        dashboard = (DashboardView) findViewById(R.id.dashboard);
        connectPanel = findViewById(R.id.connect_panel);
        secondaryRow = findViewById(R.id.panel_secondary_row);
        panelTitle = (TextView) findViewById(R.id.panel_title);
        panelStatus = (TextView) findViewById(R.id.panel_status);
        buttonPrimary = (Button) findViewById(R.id.button_primary);
        buttonSecondary = (Button) findViewById(R.id.button_secondary);
        buttonDemo = (Button) findViewById(R.id.button_demo);

        dashboard.setUnitMph(unitsMph);
        if (savedInstanceState != null) {
            dashboard.setPage(savedInstanceState.getInt(STATE_PAGE, 0), false);
        }
        dashboard.setOnDashboardListener(this);
        dashboard.setData(new VehicleData());

        buttonPrimary.setOnClickListener(v -> onPrimaryClick());
        buttonSecondary.setOnClickListener(v -> openDeviceList());
        buttonDemo.setOnClickListener(v -> {
            if (demoMode) {
                exitDemo();
            } else {
                enterDemo();
            }
        });

        session = ((PitLaneApp) getApplication()).getSession();
        renderUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        session.addListener(this);
        unitsMph = prefs.getBoolean(KEY_MPH, false);
        dashboard.setUnitMph(unitsMph);
        handler.removeCallbacks(staleCheck);
        handler.post(staleCheck);

        if (demoMode) {
            demoStart = SystemClock.elapsedRealtime();
            handler.removeCallbacks(demoTicker);
            handler.post(demoTicker);
            renderUi();
            return;
        }

        if (session.getState() == ObdSession.State.DISCONNECTED) {
            String mac = prefs.getString(KEY_MAC, null);
            if (mac != null && BluetoothPermissions.hasConnect(this)) {
                String name = prefs.getString(KEY_NAME, mac);
                session.connect(mac, name == null ? mac : name);
            }
        }
        renderUi();
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(demoTicker);
        handler.removeCallbacks(staleCheck);
        session.removeListener(this);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_DEMO, demoMode);
        outState.putInt(STATE_PAGE, dashboard.getPage());
    }

    @Override
    public void onStateChanged(ObdSession.State state, String message) {
        if (state == ObdSession.State.CONNECTED) {
            lastDataAt = SystemClock.elapsedRealtime();
        }
        renderUi();
    }

    @Override
    public void onData(VehicleData data) {
        if (demoMode) {
            return;
        }
        lastDataAt = SystemClock.elapsedRealtime();
        dashboard.setData(data);
        dashboard.setStale(false);
    }

    @Override
    public void onDashboardTap() {
        showMenu();
    }

    private void renderUi() {
        if (demoMode) {
            showDashboard(true);
            dashboard.setDemo(true);
            dashboard.setStale(false);
            updateKeepScreenOn(true);
            return;
        }
        ObdSession.State state = session.getState();
        if (state == ObdSession.State.CONNECTED) {
            showDashboard(true);
            dashboard.setDemo(false);
            dashboard.setStale(false);
            dashboard.setData(session.getSnapshot());
            lastDataAt = SystemClock.elapsedRealtime();
            updateKeepScreenOn(true);
        } else {
            showDashboard(false);
            dashboard.setDemo(false);
            updateKeepScreenOn(false);
            configurePanel(state);
        }
    }

    private void showDashboard(boolean show) {
        dashboardVisible = show;
        dashboard.setVisibility(show ? View.VISIBLE : View.GONE);
        connectPanel.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    private void configurePanel(ObdSession.State state) {
        String savedMac = prefs.getString(KEY_MAC, null);
        String savedName = prefs.getString(KEY_NAME, savedMac);
        boolean hasSaved = savedMac != null;
        boolean canConnect = hasSaved && BluetoothPermissions.hasConnect(this);

        if (state == ObdSession.State.CONNECTING || state == ObdSession.State.INITIALIZING) {
            panelTitle.setText(R.string.app_name);
            panelStatus.setText(session.getMessage());
            primaryAction = ACTION_CANCEL;
            buttonPrimary.setText(R.string.btn_cancel);
            secondaryRow.setVisibility(View.GONE);
            return;
        }

        secondaryRow.setVisibility(View.VISIBLE);
        buttonDemo.setVisibility(View.VISIBLE);
        buttonSecondary.setVisibility(hasSaved ? View.VISIBLE : View.GONE);
        buttonSecondary.setText(R.string.btn_change_short);

        if (state == ObdSession.State.ERROR) {
            panelTitle.setText(R.string.panel_title_error);
            String message = session.getMessage();
            panelStatus.setText(message == null || message.isEmpty()
                    ? getString(R.string.error_generic) : message);
            primaryAction = canConnect ? ACTION_CONNECT_SAVED : ACTION_OPEN_DEVICES;
            buttonPrimary.setText(canConnect ? R.string.btn_retry : R.string.btn_connect);
        } else {
            panelTitle.setText(R.string.app_name);
            panelStatus.setText(hasSaved
                    ? getString(R.string.panel_saved_ready, savedName == null ? savedMac : savedName)
                    : getString(R.string.panel_status_initial));
            primaryAction = canConnect ? ACTION_CONNECT_SAVED : ACTION_OPEN_DEVICES;
            buttonPrimary.setText(R.string.btn_connect);
        }
    }

    private void onPrimaryClick() {
        switch (primaryAction) {
            case ACTION_CANCEL:
                session.disconnect();
                break;
            case ACTION_CONNECT_SAVED:
                connectSaved();
                break;
            default:
                openDeviceList();
                break;
        }
    }

    private void connectSaved() {
        if (!BluetoothPermissions.hasConnect(this)) {
            openDeviceList();
            return;
        }
        String mac = prefs.getString(KEY_MAC, null);
        if (mac == null) {
            openDeviceList();
            return;
        }
        String name = prefs.getString(KEY_NAME, mac);
        session.connect(mac, name == null ? mac : name);
    }

    private void openDeviceList() {
        startActivity(new Intent(this, DeviceListActivity.class));
    }

    private void enterDemo() {
        demoMode = true;
        session.disconnect();
        dashboard.setData(DemoDrive.frame(0));
        demoStart = SystemClock.elapsedRealtime();
        handler.removeCallbacks(demoTicker);
        handler.post(demoTicker);
        renderUi();
    }

    private void exitDemo() {
        demoMode = false;
        handler.removeCallbacks(demoTicker);
        renderUi();
    }

    private void updateKeepScreenOn(boolean keepOn) {
        if (keepOn) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void showMenu() {
        final List<String> labels = new ArrayList<>();
        final List<Integer> actions = new ArrayList<>();
        boolean demo = demoMode;
        boolean connected = !demo && session.getState() == ObdSession.State.CONNECTED;

        if (connected) {
            labels.add(getString(R.string.menu_diagnostics));
            actions.add(MENU_DIAGNOSTICS);
        }
        if (!demo) {
            labels.add(getString(R.string.menu_change_adapter));
            actions.add(MENU_CHANGE_ADAPTER);
        }
        labels.add(getString(unitsMph ? R.string.menu_units_kmh : R.string.menu_units_mph));
        actions.add(MENU_TOGGLE_UNITS);
        labels.add(getString(demo ? R.string.menu_demo_stop : R.string.menu_demo_start));
        actions.add(MENU_TOGGLE_DEMO);
        if (connected) {
            labels.add(getString(R.string.menu_disconnect));
            actions.add(MENU_DISCONNECT);
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.menu_title)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> onMenuAction(actions.get(which)))
                .show();
    }

    private void onMenuAction(int action) {
        switch (action) {
            case MENU_DIAGNOSTICS:
                if (demoMode) {
                    Toast.makeText(this, R.string.demo_unavailable, Toast.LENGTH_SHORT).show();
                } else {
                    startActivity(new Intent(this, DiagnosticsActivity.class));
                }
                break;
            case MENU_CHANGE_ADAPTER:
                openDeviceList();
                break;
            case MENU_TOGGLE_UNITS:
                unitsMph = !unitsMph;
                prefs.edit().putBoolean(KEY_MPH, unitsMph).apply();
                dashboard.setUnitMph(unitsMph);
                break;
            case MENU_TOGGLE_DEMO:
                if (demoMode) {
                    exitDemo();
                } else {
                    enterDemo();
                }
                break;
            case MENU_DISCONNECT:
                session.disconnect();
                break;
            default:
                break;
        }
    }
}
