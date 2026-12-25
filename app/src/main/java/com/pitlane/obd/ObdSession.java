package com.pitlane.obd;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Handler;

import com.pitlane.model.DiagnosticReport;
import com.pitlane.model.ObdPid;
import com.pitlane.model.VehicleData;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Owns one ELM327 connection. All public methods must be called from the main thread; the
 * worker thread talks Bluetooth and posts state/data back to the main thread.
 */
public final class ObdSession {
    public enum State { DISCONNECTED, CONNECTING, INITIALIZING, CONNECTED, ERROR }

    public interface Listener {
        void onStateChanged(State state, String message);

        void onData(VehicleData data);
    }

    public interface DiagnosticsCallback {
        void onReport(DiagnosticReport report);

        void onCleared(boolean success, String message);

        void onError(String message);
    }

    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private final Context appContext;
    private final Handler mainHandler;
    private final Object lock = new Object();
    private final List<Listener> listeners = new ArrayList<>();
    private final ArrayDeque<ObdPoller.Task> tasks = new ArrayDeque<>();

    private volatile Attempt current;
    private volatile State state = State.DISCONNECTED;
    private volatile String message = "";
    private VehicleData latest = new VehicleData();

    public ObdSession(Context context, Handler mainHandler) {
        this.appContext = context.getApplicationContext();
        this.mainHandler = mainHandler;
    }

    public void addListener(Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public State getState() {
        return state;
    }

    public String getMessage() {
        return message;
    }

    public VehicleData getSnapshot() {
        synchronized (lock) {
            return latest.copy();
        }
    }

    public void connect(String mac, String name) {
        Attempt old = current;
        if (old != null) {
            old.cancel();
        }
        failPendingTasks("Connexion interrompue");
        synchronized (lock) {
            latest = new VehicleData();
        }
        Attempt attempt = new Attempt();
        current = attempt;
        applyState(State.CONNECTING, "Connexion à " + name + "…");
        new Thread(() -> runAttempt(attempt, mac, name), "elm327").start();
    }

    public void disconnect() {
        Attempt old = current;
        if (old == null && state == State.DISCONNECTED) {
            return;
        }
        current = null;
        if (old != null) {
            old.cancel();
        }
        failPendingTasks("Déconnecté");
        synchronized (lock) {
            latest = new VehicleData();
        }
        applyState(State.DISCONNECTED, "");
    }

    public void readDiagnostics(DiagnosticsCallback callback) {
        enqueueTask(ObdPoller.TASK_READ, callback);
    }

    public void clearTroubleCodes(DiagnosticsCallback callback) {
        enqueueTask(ObdPoller.TASK_CLEAR, callback);
    }

    private void enqueueTask(int kind, DiagnosticsCallback callback) {
        if (state != State.CONNECTED || current == null) {
            callback.onError("Non connecté.");
            return;
        }
        synchronized (lock) {
            tasks.add(new ObdPoller.Task(kind, callback));
        }
    }

    private void runAttempt(Attempt attempt, String mac, String name) {
        Elm327Client elm = null;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                throw new ObdError("Bluetooth indisponible sur cette montre.");
            }
            if (!adapter.isEnabled()) {
                throw new ObdError("Bluetooth désactivé.");
            }
            BluetoothDevice device = adapter.getRemoteDevice(mac);
            if (adapter.isDiscovering()) {
                adapter.cancelDiscovery();
            }
            ObdTransport transport = openTransport(device, attempt);
            if (transport == null || attempt.stopped) {
                return;
            }
            elm = new Elm327Client(transport.getInputStream(), transport.getOutputStream());

            postState(attempt, State.INITIALIZING, "Initialisation de l'ELM327…");
            try {
                elm.initialize();
            } catch (Elm327Client.TimeoutException e) {
                throw new ObdError("ELM327 muet. Vérifiez son branchement.");
            } catch (IOException e) {
                if (attempt.stopped) {
                    return;
                }
                throw new ObdError("ELM327 incomplet ou incompatible.");
            }

            // The first OBD request can take 10+ seconds while ATSP0 searches the protocol.
            postState(attempt, State.INITIALIZING, "Recherche du véhicule…");
            String supportedRaw;
            try {
                supportedRaw = elm.request("0100", 15000);
            } catch (Elm327Client.TimeoutException e) {
                throw new ObdError("Véhicule muet. Mettez le contact et réessayez.");
            }
            int mask = ObdParser.isAdapterError(supportedRaw)
                    ? 0 : ObdParser.parseSupportedMask(supportedRaw);
            if (mask == 0) {
                throw new ObdError("Véhicule muet. Mettez le contact et réessayez.");
            }

            // PIDs above 0x20 (oil temperature 0x5C) are listed by 0120. The answer is
            // optional: without it those values are simply not polled and show "--".
            int mask2 = 0;
            try {
                String raw = elm.request("0120", 2000);
                if (!ObdParser.isAdapterError(raw)) {
                    mask2 = ObdParser.parseSupportedMask(raw, 0x20);
                }
            } catch (Elm327Client.TimeoutException ignored) {
            }

            List<ObdPid> fast = new ArrayList<>();
            List<ObdPid> slow = new ArrayList<>();
            for (ObdPid pid : new ObdPid[]{ObdPid.RPM, ObdPid.SPEED}) {
                if (ObdParser.isPidSupported(mask, pid.getPid())) {
                    fast.add(pid);
                }
            }
            for (ObdPid pid : new ObdPid[]{ObdPid.COOLANT, ObdPid.INTAKE_TEMP, ObdPid.LOAD,
                    ObdPid.THROTTLE, ObdPid.VOLTAGE, ObdPid.MAF, ObdPid.MAP,
                    ObdPid.TIMING_ADVANCE, ObdPid.FUEL_TRIM_SHORT, ObdPid.FUEL_TRIM_LONG,
                    ObdPid.FUEL_LEVEL}) {
                if (!pid.isStandardPid() || ObdParser.isPidSupported(mask, pid.getPid())) {
                    slow.add(pid);
                }
            }
            if (ObdParser.isPidSupported(mask2, ObdPid.OIL_TEMP.getPid() - 0x40)) {
                slow.add(ObdPid.OIL_TEMP);
            }
            if (fast.isEmpty() && slow.isEmpty()) {
                for (ObdPid pid : ObdPid.values()) {
                    if (pid.isStandardPid()) {
                        fast.add(pid);
                    }
                }
            }

            postState(attempt, State.CONNECTED, name);
            ObdPoller poller = new ObdPoller(elm, fast, slow, ObdPoller.POLL_TIMEOUT_MS,
                    () -> pollTask(attempt),
                    () -> attempt.stopped || current != attempt,
                    snapshot -> publishData(attempt, snapshot));
            try {
                poller.run();
            } catch (ObdPoller.PollException e) {
                throw new ObdError(e.getMessage());
            }
        } catch (ObdError e) {
            if (!attempt.stopped && current == attempt) {
                postState(attempt, State.ERROR, e.getMessage());
            }
        } catch (SecurityException e) {
            if (!attempt.stopped && current == attempt) {
                postState(attempt, State.ERROR, "Autorisation Bluetooth refusée.");
            }
        } catch (Exception e) {
            if (!attempt.stopped && current == attempt) {
                postState(attempt, State.ERROR, "Connexion perdue. Vérifiez l'adaptateur.");
            }
        } finally {
            if (elm != null) {
                elm.close();
            }
            ObdTransport transport = attempt.transport;
            attempt.transport = null;
            if (transport != null) {
                transport.close();
            }
            BluetoothSocket socket = attempt.socket;
            attempt.socket = null;
            closeQuietly(socket);
            if (current == attempt) {
                failPendingTasks("Connexion perdue");
            }
        }
    }

    // Callers request BLUETOOTH_CONNECT before connect(); SecurityException is handled as an error.
    @SuppressLint("MissingPermission")
    private ObdTransport openTransport(BluetoothDevice device, Attempt attempt) throws IOException, ObdError {
        int type = device.getType();
        if (type == BluetoothDevice.DEVICE_TYPE_LE) {
            try {
                ObdTransport ble = openBle(device, attempt);
                if (ble != null) {
                    return ble;
                }
            } catch (IOException e) {
                if (attempt.stopped) {
                    return null;
                }
                throw new ObdError("Connexion BLE impossible.");
            }
            return null;
        }

        // Classic/dual adapters keep the existing SPP path; fail over to BLE for dual-mode devices.
        try {
            ObdTransport classic = openClassic(device, attempt);
            if (classic != null) {
                return classic;
            }
            if (attempt.stopped) {
                return null;
            }
        } catch (IOException ignored) {
            if (attempt.stopped) {
                return null;
            }
        }
        if (type == BluetoothDevice.DEVICE_TYPE_CLASSIC) {
            throw new ObdError("Connexion à l'adaptateur impossible.");
        }
        try {
            ObdTransport ble = openBle(device, attempt);
            if (ble != null) {
                return ble;
            }
        } catch (IOException ignored) {
            // Reported below.
        }
        if (attempt.stopped) {
            return null;
        }
        throw new ObdError(type == BluetoothDevice.DEVICE_TYPE_LE
                ? "Connexion BLE impossible." : "Connexion à l'adaptateur impossible.");
    }

    private ObdTransport openBle(BluetoothDevice device, Attempt attempt) throws IOException {
        BleElm327Transport transport = new BleElm327Transport(appContext, device);
        attempt.transport = transport;
        if (attempt.stopped) {
            transport.close();
            return null;
        }
        try {
            transport.open();
        } catch (IOException e) {
            attempt.transport = null;
            transport.close();
            throw e;
        }
        if (attempt.stopped) {
            attempt.transport = null;
            transport.close();
            return null;
        }
        return transport;
    }

    private ObdTransport openClassic(BluetoothDevice device, Attempt attempt) throws IOException {
        BluetoothSocket socket = openSocket(device, attempt);
        if (socket == null) {
            return null;
        }
        final InputStream in = socket.getInputStream();
        final OutputStream out = socket.getOutputStream();
        ObdTransport transport = new ObdTransport() {
            @Override
            public InputStream getInputStream() {
                return in;
            }

            @Override
            public OutputStream getOutputStream() {
                return out;
            }

            @Override
            public void close() {
                closeQuietly(socket);
            }
        };
        attempt.transport = transport;
        return transport;
    }

    private BluetoothSocket openSocket(BluetoothDevice device, Attempt attempt) throws IOException {
        try {
            BluetoothSocket socket = attemptConnect(
                    device.createRfcommSocketToServiceRecord(SPP_UUID), attempt);
            if (socket != null) {
                return socket;
            }
            if (attempt.stopped) {
                return null;
            }
        } catch (SecurityException e) {
            throw e;
        } catch (IOException ignored) {
            // Try the next socket flavour below.
        }
        if (attempt.stopped) {
            return null;
        }
        try {
            BluetoothSocket socket = attemptConnect(
                    device.createInsecureRfcommSocketToServiceRecord(SPP_UUID), attempt);
            if (socket != null) {
                return socket;
            }
            if (attempt.stopped) {
                return null;
            }
        } catch (SecurityException e) {
            throw e;
        } catch (IOException ignored) {
            // Fall through to the channel-1 trick used by some ELM327 clones.
        }
        if (attempt.stopped) {
            return null;
        }
        try {
            // shortcut: legacy clones only expose RFCOMM channel 1, no standard SPP UUID record.
            Method method = device.getClass().getMethod("createRfcommSocket", int.class);
            BluetoothSocket socket = attemptConnect((BluetoothSocket) method.invoke(device, 1), attempt);
            if (socket != null) {
                return socket;
            }
        } catch (SecurityException e) {
            throw e;
        } catch (Exception ignored) {
            // Reported below as a connection failure.
        }
        if (attempt.stopped) {
            return null;
        }
        throw new IOException("SPP indisponible");
    }

    private BluetoothSocket attemptConnect(BluetoothSocket socket, Attempt attempt) throws IOException {
        attempt.socket = socket;
        if (attempt.stopped) {
            closeQuietly(socket);
            return null;
        }
        try {
            socket.connect();
            return socket;
        } catch (SecurityException e) {
            attempt.socket = null;
            closeQuietly(socket);
            throw e;
        } catch (IOException e) {
            attempt.socket = null;
            closeQuietly(socket);
            if (attempt.stopped) {
                return null;
            }
            throw e;
        }
    }

    private ObdPoller.Task pollTask(final Attempt attempt) {
        ObdPoller.Task task;
        synchronized (lock) {
            task = tasks.poll();
        }
        if (task == null) {
            return null;
        }
        final DiagnosticsCallback callback = task.callback;
        DiagnosticsCallback posted = new DiagnosticsCallback() {
            @Override
            public void onReport(final DiagnosticReport report) {
                postTask(attempt, () -> callback.onReport(report));
            }

            @Override
            public void onCleared(final boolean success, final String message) {
                postTask(attempt, () -> callback.onCleared(success, message));
            }

            @Override
            public void onError(final String message) {
                postTask(attempt, () -> callback.onError(message));
            }
        };
        return new ObdPoller.Task(task.kind, posted);
    }

    private void failPendingTasks(String error) {
        List<ObdPoller.Task> failed;
        synchronized (lock) {
            failed = new ArrayList<>(tasks);
            tasks.clear();
        }
        for (ObdPoller.Task task : failed) {
            mainHandler.post(() -> task.callback.onError(error));
        }
    }

    private void postState(final Attempt attempt, final State newState, final String newMessage) {
        mainHandler.post(() -> {
            if (current != attempt) {
                return;
            }
            applyState(newState, newMessage);
        });
    }

    private void applyState(State newState, String newMessage) {
        state = newState;
        message = newMessage == null ? "" : newMessage;
        if (newState == State.ERROR) {
            failPendingTasks("Connexion perdue");
        }
        for (Listener listener : new ArrayList<>(listeners)) {
            listener.onStateChanged(newState, message);
        }
    }

    private void publishData(final Attempt attempt, final VehicleData snapshot) {
        synchronized (lock) {
            latest = snapshot;
        }
        mainHandler.post(() -> {
            if (current != attempt) {
                return;
            }
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onData(snapshot);
            }
        });
    }

    private void postTask(final Attempt attempt, final Runnable action) {
        mainHandler.post(() -> {
            if (current == attempt && state == State.CONNECTED) {
                action.run();
            }
        });
    }

    private static void closeQuietly(BluetoothSocket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static final class Attempt {
        volatile boolean stopped;
        volatile BluetoothSocket socket;
        volatile ObdTransport transport;

        void cancel() {
            stopped = true;
            closeQuietly(socket);
            ObdTransport currentTransport = transport;
            if (currentTransport != null) {
                currentTransport.close();
            }
        }
    }

    private static final class ObdError extends Exception {
        ObdError(String message) {
            super(message);
        }
    }
}
