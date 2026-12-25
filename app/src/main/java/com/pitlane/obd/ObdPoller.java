package com.pitlane.obd;

import com.pitlane.model.DiagnosticReport;
import com.pitlane.model.MonitorStatus;
import com.pitlane.model.ObdPid;
import com.pitlane.model.VehicleData;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Poll loop of one connected ELM327: fast PIDs every cycle, one slow PID per cycle, and queued
 * diagnostic commands between cycles. Pure Java so it can be unit-tested on the JVM.
 */
final class ObdPoller {
    static final int TASK_READ = 0;
    static final int TASK_CLEAR = 1;
    static final int MAX_CONSECUTIVE_TIMEOUTS = 3;
    static final long POLL_TIMEOUT_MS = 1500;
    private static final long PUBLISH_INTERVAL_NS = TimeUnit.MILLISECONDS.toNanos(100);

    /** The adapter stopped answering; the session reports this message as an error. */
    static final class PollException extends Exception {
        PollException(String message) {
            super(message);
        }
    }

    interface StopCheck {
        boolean stopped();
    }

    interface TaskSource {
        Task next();
    }

    interface Listener {
        void onData(VehicleData snapshot);
    }

    static final class Task {
        final int kind;
        final ObdSession.DiagnosticsCallback callback;

        Task(int kind, ObdSession.DiagnosticsCallback callback) {
            this.kind = kind;
            this.callback = callback;
        }
    }

    private final Elm327Client elm;
    private final List<ObdPid> fast;
    private final List<ObdPid> slow;
    private final long pollTimeoutMs;
    private final TaskSource taskSource;
    private final StopCheck stopCheck;
    private final Listener listener;

    ObdPoller(Elm327Client elm, List<ObdPid> fast, List<ObdPid> slow, long pollTimeoutMs,
              TaskSource taskSource, StopCheck stopCheck, Listener listener) {
        this.elm = elm;
        this.fast = fast;
        this.slow = slow;
        this.pollTimeoutMs = pollTimeoutMs;
        this.taskSource = taskSource;
        this.stopCheck = stopCheck;
        this.listener = listener;
    }

    void run() throws IOException, PollException {
        VehicleData working = new VehicleData();
        int slowIndex = 0;
        int consecutiveTimeouts = 0;
        long lastPublish = System.nanoTime() - PUBLISH_INTERVAL_NS;
        boolean gotData = false;
        while (!stopCheck.stopped()) {
            for (ObdPid pid : fast) {
                if (stopCheck.stopped()) {
                    break;
                }
                Integer result = poll(pid, working);
                if (result == null) {
                    if (++consecutiveTimeouts >= MAX_CONSECUTIVE_TIMEOUTS) {
                        throw new PollException("ELM327 ne répond plus.");
                    }
                } else {
                    consecutiveTimeouts = 0;
                    gotData |= result == 1;
                }
            }
            if (stopCheck.stopped()) {
                break;
            }
            if (!slow.isEmpty()) {
                ObdPid pid = slow.get(slowIndex % slow.size());
                slowIndex++;
                Integer result = poll(pid, working);
                if (result == null) {
                    if (++consecutiveTimeouts >= MAX_CONSECUTIVE_TIMEOUTS) {
                        throw new PollException("ELM327 ne répond plus.");
                    }
                } else {
                    consecutiveTimeouts = 0;
                    gotData |= result == 1;
                }
            }

            Task task;
            while (!stopCheck.stopped() && (task = taskSource.next()) != null) {
                execute(task);
            }

            // With the ignition off the adapter answers "NO DATA": keep the last values
            // and stop publishing so the UI can flag the signal as lost.
            long now = System.nanoTime();
            if (gotData && now - lastPublish >= PUBLISH_INTERVAL_NS) {
                lastPublish = now;
                gotData = false;
                listener.onData(working.copy());
            }
        }
    }

    /** Returns null on timeout, 1 when a value was decoded, 0 when the reply had no data. */
    private Integer poll(ObdPid pid, VehicleData working) throws IOException {
        try {
            String raw = elm.request(pid.getCommand(), pollTimeoutMs);
            float value = ObdParser.parsePid(pid, raw);
            if (Float.isNaN(value)) {
                return 0;
            }
            working.set(pid, value);
            return 1;
        } catch (Elm327Client.TimeoutException e) {
            return null;
        }
    }

    private String requestOptional(String command, long timeoutMs) throws IOException {
        try {
            return elm.request(command, timeoutMs);
        } catch (Elm327Client.TimeoutException e) {
            return null;
        }
    }

    private void execute(Task task) throws IOException {
        if (task.kind == TASK_READ) {
            String statusRaw = null;
            try {
                statusRaw = elm.requestWithRetry("0101", 2000);
            } catch (Elm327Client.TimeoutException ignored) {
                // Readiness is optional; codes are still useful without it.
            }
            String codesRaw;
            try {
                codesRaw = elm.requestWithRetry("03", 3000);
            } catch (Elm327Client.TimeoutException e) {
                task.callback.onError("Délai dépassé pendant la lecture des codes.");
                return;
            }
            if (!ObdParser.isServiceAck(codesRaw, 0x43)) {
                task.callback.onError("Le véhicule n'a pas répondu. Contact mis ?");
                return;
            }
            boolean statusOk = statusRaw != null && !ObdParser.isAdapterError(statusRaw)
                    && ObdParser.hasMonitorStatus(statusRaw);
            List<String> codes = ObdParser.parseTroubleCodes(codesRaw);
            boolean milOn = statusOk && ObdParser.isMilOn(statusRaw);
            int count = Math.max(codes.size(), statusOk ? ObdParser.parseDtcCount(statusRaw) : 0);
            MonitorStatus monitors = statusOk ? ObdParser.parseMonitors(statusRaw) : null;

            String pendingRaw = requestOptional("07", 2000);
            String permanentRaw = requestOptional("0A", 2000);
            String vinRaw = requestOptional("0902", 3000);
            List<String> pending = pendingRaw == null || ObdParser.isAdapterError(pendingRaw)
                    ? java.util.Collections.<String>emptyList()
                    : ObdParser.parseTroubleCodes(pendingRaw, 0x47);
            List<String> permanent = permanentRaw == null || ObdParser.isAdapterError(permanentRaw)
                    ? java.util.Collections.<String>emptyList()
                    : ObdParser.parseTroubleCodes(permanentRaw, 0x4A);
            String vin = vinRaw == null || ObdParser.isAdapterError(vinRaw)
                    ? null : ObdParser.parseVin(vinRaw);
            task.callback.onReport(new DiagnosticReport(statusOk, milOn, count, codes, monitors,
                    pending, permanent, vin));
        } else if (task.kind == TASK_CLEAR) {
            String raw;
            try {
                raw = elm.requestWithRetry("04", 3000);
            } catch (Elm327Client.TimeoutException e) {
                task.callback.onCleared(false, "Délai dépassé pendant l'effacement.");
                return;
            }
            boolean ok = !ObdParser.isAdapterError(raw) && ObdParser.isServiceAck(raw, 0x44);
            String reply = ok ? "Codes effacés." : "Effacement refusé. Contact mis, moteur arrêté ?";
            task.callback.onCleared(ok, reply);
        }
    }
}
