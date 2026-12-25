package com.pitlane;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;

import com.pitlane.model.DiagnosticReport;
import com.pitlane.model.DtcDescriptions;
import com.pitlane.model.MonitorStatus;
import com.pitlane.obd.ObdSession;
import com.pitlane.ui.WearUi;

import java.util.ArrayList;
import java.util.List;

/** Reads/clears stored DTCs and shows MIL + readiness monitors on the same live session. */
public class DiagnosticsActivity extends Activity implements ObdSession.Listener {
    private ObdSession session;
    private TextView statusView;
    private TextView milView;
    private TextView countsView;
    private TextView monitorsView;
    private TextView notReadyView;
    private TextView codesView;
    private TextView pendingView;
    private TextView permanentView;
    private TextView vinView;
    private ScrollView scrollView;
    private Button reloadButton;
    private Button clearButton;

    private boolean active;
    private boolean loading;
    private boolean hasReport;
    private boolean canClear;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WearUi.enterFullscreen(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_diagnostics);

        statusView = (TextView) findViewById(R.id.diag_status);
        milView = (TextView) findViewById(R.id.diag_mil);
        countsView = (TextView) findViewById(R.id.diag_counts);
        monitorsView = (TextView) findViewById(R.id.diag_monitors);
        notReadyView = (TextView) findViewById(R.id.diag_not_ready);
        codesView = (TextView) findViewById(R.id.diag_codes);
        pendingView = (TextView) findViewById(R.id.diag_pending);
        permanentView = (TextView) findViewById(R.id.diag_permanent);
        vinView = (TextView) findViewById(R.id.diag_vin);
        scrollView = (ScrollView) findViewById(R.id.diag_scroll);
        reloadButton = (Button) findViewById(R.id.diag_reload);
        clearButton = (Button) findViewById(R.id.diag_clear);
        Button backButton = (Button) findViewById(R.id.diag_back);

        reloadButton.setOnClickListener(v -> read());
        clearButton.setOnClickListener(v -> confirmClear());
        backButton.setOnClickListener(v -> finish());
        session = ((PitLaneApp) getApplication()).getSession();
    }

    @Override
    protected void onStart() {
        super.onStart();
        active = true;
        loading = false;
        session.addListener(this);
        if (session.getState() == ObdSession.State.CONNECTED) {
            read();
        } else {
            showDisconnected();
        }
    }

    @Override
    protected void onStop() {
        active = false;
        session.removeListener(this);
        super.onStop();
    }

    @Override
    public void onStateChanged(ObdSession.State state, String message) {
        if (state == ObdSession.State.CONNECTED) {
            if (!loading && !hasReport) {
                read();
            }
        } else if (state == ObdSession.State.CONNECTING || state == ObdSession.State.INITIALIZING) {
            loading = false;
            showStatus(message, getResources().getColor(R.color.accent));
            setActionsEnabled(false, false);
        } else {
            loading = false;
            showDisconnected();
        }
    }

    @Override
    public void onData(com.pitlane.model.VehicleData data) {
        // Live polling keeps running in the background; this screen only handles diagnostics.
    }

    private void read() {
        if (session.getState() != ObdSession.State.CONNECTED) {
            showDisconnected();
            return;
        }
        loading = true;
        hasReport = false;
        canClear = false;
        showStatus(getString(R.string.diag_loading), getResources().getColor(R.color.accent));
        setActionsEnabled(false, false);
        clearReport();
        scrollView.scrollTo(0, 0);
        session.readDiagnostics(new ObdSession.DiagnosticsCallback() {
            @Override
            public void onReport(DiagnosticReport report) {
                if (!active) {
                    return;
                }
                loading = false;
                showReport(report);
            }

            @Override
            public void onCleared(boolean success, String message) {
            }

            @Override
            public void onError(String message) {
                if (!active) {
                    return;
                }
                loading = false;
                showError(message);
            }
        });
    }

    private void confirmClear() {
        if (!canClear || loading || session.getState() != ObdSession.State.CONNECTED) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.diag_clear_confirm_title)
                .setMessage(R.string.diag_clear_confirm_msg)
                .setPositiveButton(R.string.diag_clear_yes, (dialog, which) -> clearCodes())
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void clearCodes() {
        if (loading || session.getState() != ObdSession.State.CONNECTED) {
            showDisconnected();
            return;
        }
        loading = true;
        showStatus(getString(R.string.diag_clearing), getResources().getColor(R.color.accent));
        setActionsEnabled(false, false);
        session.clearTroubleCodes(new ObdSession.DiagnosticsCallback() {
            @Override
            public void onReport(DiagnosticReport report) {
            }

            @Override
            public void onCleared(boolean success, String message) {
                if (!active) {
                    return;
                }
                loading = false;
                if (success) {
                    read();
                } else {
                    showStatus(message, getResources().getColor(R.color.danger));
                    setActionsEnabled(true, canClear);
                }
            }

            @Override
            public void onError(String message) {
                if (!active) {
                    return;
                }
                loading = false;
                showError(message);
            }
        });
    }

    private void showReport(DiagnosticReport report) {
        hasReport = true;
        statusView.setVisibility(View.GONE);
        scrollView.scrollTo(0, 0);

        if (!report.milKnown) {
            milView.setText(R.string.diag_mil_unknown);
            milView.setTextColor(getResources().getColor(R.color.text_secondary));
        } else if (report.milOn) {
            milView.setText(R.string.diag_mil_on);
            milView.setTextColor(getResources().getColor(R.color.danger));
        } else {
            milView.setText(R.string.diag_mil_off);
            milView.setTextColor(getResources().getColor(R.color.success));
        }

        countsView.setText(getString(R.string.diag_codes_count, report.codeCount));
        countsView.setVisibility(View.VISIBLE);

        MonitorStatus monitors = report.monitors;
        if (monitors != null && monitors.totalCount > 0) {
            monitorsView.setText(getString(R.string.diag_monitors, monitors.readyCount, monitors.totalCount));
            monitorsView.setVisibility(View.VISIBLE);
            if (monitors.notReady.isEmpty()) {
                notReadyView.setVisibility(View.GONE);
            } else {
                notReadyView.setText(getString(R.string.diag_not_ready, TextUtils.join(", ", monitors.notReady)));
                notReadyView.setVisibility(View.VISIBLE);
            }
        } else {
            monitorsView.setText(R.string.diag_monitors_none);
            monitorsView.setVisibility(View.VISIBLE);
            notReadyView.setVisibility(View.GONE);
        }

        if (report.codes.isEmpty()) {
            codesView.setText(R.string.diag_no_codes);
            codesView.setTextColor(getResources().getColor(R.color.text_secondary));
        } else {
            codesView.setText(formatCodes(report.codes));
            codesView.setTextColor(getResources().getColor(R.color.text_primary));
        }
        codesView.setVisibility(View.VISIBLE);

        pendingView.setText(report.pendingCodes.isEmpty()
                ? getString(R.string.diag_pending_none)
                : getString(R.string.diag_pending) + "\n" + formatCodes(report.pendingCodes));
        pendingView.setVisibility(View.VISIBLE);

        permanentView.setText(report.permanentCodes.isEmpty()
                ? getString(R.string.diag_permanent_none)
                : getString(R.string.diag_permanent) + "\n" + formatCodes(report.permanentCodes));
        permanentView.setVisibility(View.VISIBLE);

        if (report.vin == null || report.vin.isEmpty()) {
            vinView.setVisibility(View.GONE);
        } else {
            vinView.setText(getString(R.string.diag_vin, report.vin));
            vinView.setVisibility(View.VISIBLE);
        }

        canClear = report.codeCount > 0 || report.milOn || !report.codes.isEmpty();
        setActionsEnabled(true, canClear);
    }

    private static String formatCodes(List<String> codes) {
        List<String> lines = new ArrayList<>();
        for (String code : codes) {
            lines.add(code + " — " + DtcDescriptions.describe(code));
        }
        return TextUtils.join("\n", lines);
    }

    private void showStatus(String text, int color) {
        if (text == null || text.isEmpty()) {
            statusView.setVisibility(View.GONE);
            return;
        }
        statusView.setText(text);
        statusView.setTextColor(color);
        statusView.setVisibility(View.VISIBLE);
    }

    private void showError(String message) {
        hasReport = false;
        canClear = false;
        clearReport();
        showStatus(message, getResources().getColor(R.color.danger));
        setActionsEnabled(session.getState() == ObdSession.State.CONNECTED, false);
    }

    private void showDisconnected() {
        hasReport = false;
        canClear = false;
        loading = false;
        clearReport();
        showStatus(getString(R.string.diag_not_connected), getResources().getColor(R.color.warning));
        setActionsEnabled(false, false);
    }

    private void clearReport() {
        milView.setText(R.string.diag_mil_unknown);
        milView.setTextColor(getResources().getColor(R.color.text_secondary));
        countsView.setText("");
        monitorsView.setText("");
        notReadyView.setText("");
        codesView.setText("");
        pendingView.setText("");
        permanentView.setText("");
        vinView.setText("");
    }

    private void setActionsEnabled(boolean reload, boolean clear) {
        reloadButton.setEnabled(reload);
        clearButton.setEnabled(clear);
    }
}
