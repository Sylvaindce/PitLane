package com.pitlane;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.pitlane.model.CsvLogger;
import com.pitlane.model.DashboardConfig;
import com.pitlane.model.DemoDrive;
import com.pitlane.model.ObdPid;
import com.pitlane.model.TripComputer;
import com.pitlane.model.VehicleData;
import com.pitlane.obd.ObdSession;
import com.pitlane.ui.DashboardView;
import com.pitlane.ui.WearUi;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Standalone watch dashboard: connects straight to a paired ELM327 and shows live data. */
public class MainActivity extends Activity implements ObdSession.Listener, DashboardView.OnDashboardListener {
    private static final String PREFS = "pitlane";
    private static final String KEY_MAC = "adapter_mac";
    private static final String KEY_NAME = "adapter_name";
    private static final String KEY_MPH = "unit_mph";
    private static final String KEY_REDLINE = "rpm_redline";
    private static final String KEY_CSV = "csv_logging";
    private static final String KEY_TILES = "dashboard_tiles";
    private static final String KEY_TRIP_PAGE = "trip_page";
    private static final int DEFAULT_REDLINE = 6500;
    private static final int[] REDLINE_STEPS = {5000, 5500, 6000, 6500, 7000, 7500};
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
    private static final int MENU_TOGGLE_REDLINE = 5;
    private static final int MENU_RESET_TRIP = 6;
    private static final int MENU_TOGGLE_CSV = 7;
    private static final int MENU_CUSTOMIZE = 8;

    private static final long STALE_AFTER_MS = 3000L;
    private static final long DATA_PUBLISH_MS = 100L;
    private static final long SHIFT_ALERT_INTERVAL_MS = 800L;
    private static final long CSV_INTERVAL_MS = 1000L;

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
    private final TripComputer trip = new TripComputer();
    private DashboardConfig dashboardConfig;
    private boolean demoMode;
    private boolean dashboardVisible;
    private boolean unitsMph;
    private int rpmRedline = DEFAULT_REDLINE;
    private boolean csvEnabled;
    private HandlerThread csvThread;
    private Handler csvHandler;
    private CsvLogger csvLogger;
    private long lastCsvLogAt;
    private long lastShiftAlertAt;
    private int primaryAction = ACTION_OPEN_DEVICES;
    private long lastDataAt;
    private long demoStart;

    private final Runnable demoTicker = new Runnable() {
        @Override
        public void run() {
            if (!demoMode) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            VehicleData data = DemoDrive.frame(now - demoStart);
            trip.update(data, now);
            dashboard.setData(data);
            maybeShiftAlert(data, now);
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
        rpmRedline = prefs.getInt(KEY_REDLINE, DEFAULT_REDLINE);
        csvEnabled = prefs.getBoolean(KEY_CSV, false);
        dashboardConfig = DashboardConfig.decode(
                prefs.getString(KEY_TILES, null),
                prefs.getBoolean(KEY_TRIP_PAGE, true),
                prefs.contains(KEY_TILES));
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
        dashboard.setRedline(rpmRedline);
        dashboard.setTrip(trip);
        dashboard.setConfig(dashboardConfig);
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
        dashboard.setRedline(rpmRedline);
        if (csvEnabled) {
            startCsv();
        }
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
        stopCsv();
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
        long now = SystemClock.elapsedRealtime();
        lastDataAt = now;
        trip.update(data, now);
        dashboard.setData(data);
        dashboard.setStale(false);
        maybeShiftAlert(data, now);
        logCsv(data, now);
    }

    private void maybeShiftAlert(VehicleData data, long now) {
        float rpm = data.get(ObdPid.RPM);
        if (!Float.isNaN(rpm) && rpm >= rpmRedline
                && now - lastShiftAlertAt >= SHIFT_ALERT_INTERVAL_MS) {
            lastShiftAlertAt = now;
            dashboard.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    }

    private void logCsv(VehicleData data, long now) {
        Handler handlerAtStart = csvHandler;
        CsvLogger logger = csvLogger;
        if (!csvEnabled || handlerAtStart == null || logger == null
                || now - lastCsvLogAt < CSV_INTERVAL_MS) {
            return;
        }
        lastCsvLogAt = now;
        final VehicleData copy = data.copy();
        final long wallClockMs = System.currentTimeMillis();
        handlerAtStart.post(() -> {
            try {
                logger.append(copy, wallClockMs);
            } catch (IOException ignored) {
                // Logging is best-effort; driving data must keep flowing.
            }
        });
    }

    private File csvFile() {
        File dir = getExternalFilesDir("logs");
        if (dir == null) {
            dir = new File(getFilesDir(), "logs");
        }
        return new File(dir, "pitlane.csv");
    }

    private void startCsv() {
        if (csvHandler != null) {
            return;
        }
        csvLogger = new CsvLogger(csvFile());
        csvThread = new HandlerThread("csv-logger");
        csvThread.start();
        csvHandler = new Handler(csvThread.getLooper());
        lastCsvLogAt = 0;
    }

    private void stopCsv() {
        Handler handlerToStop = csvHandler;
        HandlerThread threadToStop = csvThread;
        CsvLogger logger = csvLogger;
        csvHandler = null;
        csvThread = null;
        csvLogger = null;
        if (handlerToStop != null && logger != null) {
            handlerToStop.post(logger::close);
        }
        if (threadToStop != null) {
            threadToStop.quitSafely();
        }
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
        trip.reset();
        dashboard.setTrip(trip);
        dashboard.setData(DemoDrive.frame(0));
        demoStart = SystemClock.elapsedRealtime();
        lastShiftAlertAt = 0;
        handler.removeCallbacks(demoTicker);
        handler.post(demoTicker);
        renderUi();
    }

    private void exitDemo() {
        demoMode = false;
        handler.removeCallbacks(demoTicker);
        trip.reset();
        dashboard.setTrip(trip);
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
        labels.add(getString(R.string.menu_customize));
        actions.add(MENU_CUSTOMIZE);
        labels.add(getString(unitsMph ? R.string.menu_units_kmh : R.string.menu_units_mph));
        actions.add(MENU_TOGGLE_UNITS);
        labels.add(getString(R.string.menu_redline, rpmRedline));
        actions.add(MENU_TOGGLE_REDLINE);
        labels.add(getString(R.string.menu_reset_trip));
        actions.add(MENU_RESET_TRIP);
        labels.add(getString(csvEnabled ? R.string.menu_csv_on : R.string.menu_csv_off));
        actions.add(MENU_TOGGLE_CSV);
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
            case MENU_CUSTOMIZE:
                showCustomizeDialog();
                break;
            case MENU_TOGGLE_UNITS:
                unitsMph = !unitsMph;
                prefs.edit().putBoolean(KEY_MPH, unitsMph).apply();
                dashboard.setUnitMph(unitsMph);
                break;
            case MENU_TOGGLE_REDLINE:
                rpmRedline = nextRedline(rpmRedline);
                prefs.edit().putInt(KEY_REDLINE, rpmRedline).apply();
                dashboard.setRedline(rpmRedline);
                break;
            case MENU_RESET_TRIP:
                trip.reset();
                dashboard.setTrip(trip);
                Toast.makeText(this, R.string.trip_reset_done, Toast.LENGTH_SHORT).show();
                break;
            case MENU_TOGGLE_CSV:
                csvEnabled = !csvEnabled;
                prefs.edit().putBoolean(KEY_CSV, csvEnabled).apply();
                if (csvEnabled) {
                    startCsv();
                    Toast.makeText(this, getString(R.string.csv_enabled_path, "logs/pitlane.csv"),
                            Toast.LENGTH_SHORT).show();
                } else {
                    stopCsv();
                    Toast.makeText(this, R.string.csv_disabled, Toast.LENGTH_SHORT).show();
                }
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

    private void showCustomizeDialog() {
        final ObdPid[] options = DashboardConfig.selectableTiles();
        final String[] labels = new String[options.length + 1];
        final boolean[] checked = new boolean[options.length + 1];
        for (int i = 0; i < options.length; i++) {
            labels[i] = options[i].getLabel();
            checked[i] = dashboardConfig.getTiles().contains(options[i]);
        }
        labels[options.length] = getString(R.string.config_trip_page);
        checked[options.length] = dashboardConfig.isShowTrip();
        new AlertDialog.Builder(this)
                .setTitle(R.string.menu_customize)
                .setMultiChoiceItems(labels, checked,
                        (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(R.string.btn_ok, (dialog, which) -> {
                    List<ObdPid> selected = new ArrayList<>();
                    for (int i = 0; i < options.length; i++) {
                        if (checked[i]) {
                            selected.add(options[i]);
                        }
                    }
                    dashboardConfig = new DashboardConfig(selected, checked[options.length]);
                    prefs.edit()
                            .putString(KEY_TILES, dashboardConfig.encodeTiles())
                            .putBoolean(KEY_TRIP_PAGE, dashboardConfig.isShowTrip())
                            .apply();
                    dashboard.setConfig(dashboardConfig);
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private static int nextRedline(int current) {
        for (int step : REDLINE_STEPS) {
            if (step > current) {
                return step;
            }
        }
        return REDLINE_STEPS[0];
    }
}
