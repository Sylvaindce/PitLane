package com.pitlane.obd;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.content.Context;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Bluetooth Low Energy GATT transport for generic ELM327 BLE adapters. Finds the first
 * characteristic (or service pair) that can be written and notified, then exposes the
 * notification stream as an InputStream.
 */
@SuppressLint("MissingPermission") // ObdSession only opens this after BLUETOOTH_CONNECT is granted.
final class BleElm327Transport implements ObdTransport {
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final long CONNECT_TIMEOUT_MS = 12000L;
    private static final long DISCOVERY_TIMEOUT_MS = 8000L;
    private static final long OP_TIMEOUT_MS = 3000L;
    private static final int MAX_CHUNK = 20;

    private final Context context;
    private final BluetoothDevice device;
    private final Object lock = new Object();
    private final ArrayDeque<Byte> rx = new ArrayDeque<>();
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar;
    private BluetoothGattCharacteristic notifyChar;
    private boolean connected;
    private boolean servicesDiscovered;
    private boolean descriptorDone;
    private int descriptorStatus;
    private boolean closed;
    private boolean writeDone;
    private boolean writeOk;
    private boolean useNoResponse;

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            synchronized (lock) {
                if (newState == BluetoothGatt.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    connected = true;
                } else if (newState == BluetoothGatt.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                    connected = false;
                    closed = true;
                }
                lock.notifyAll();
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            synchronized (lock) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    servicesDiscovered = true;
                } else {
                    closed = true;
                }
                lock.notifyAll();
            }
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor descriptor, int status) {
            synchronized (lock) {
                descriptorDone = true;
                descriptorStatus = status;
                lock.notifyAll();
            }
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic characteristic, int status) {
            synchronized (lock) {
                writeDone = true;
                writeOk = status == BluetoothGatt.GATT_SUCCESS;
                lock.notifyAll();
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic characteristic) {
            handleNotification(characteristic);
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic characteristic, byte[] value) {
            handleNotification(value);
        }
    };

    private final InputStream input = new InputStream() {
        @Override
        public int available() {
            synchronized (lock) {
                return rx.size();
            }
        }

        @Override
        public int read() {
            synchronized (lock) {
                Byte value = rx.poll();
                return value == null ? -1 : value & 0xFF;
            }
        }

        @Override
        public int read(byte[] b, int off, int len) {
            if (len <= 0) {
                return 0;
            }
            synchronized (lock) {
                if (rx.isEmpty()) {
                    return -1;
                }
                int count = 0;
                while (count < len && !rx.isEmpty()) {
                    b[off + count] = rx.poll();
                    count++;
                }
                return count;
            }
        }
    };

    private final OutputStream output = new OutputStream() {
        @Override
        public void write(int b) throws IOException {
            write(new byte[]{(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            send(b, off, len);
        }
    };

    BleElm327Transport(Context context, BluetoothDevice device) {
        this.context = context.getApplicationContext();
        this.device = device;
    }

    @Override
    public InputStream getInputStream() {
        return input;
    }

    @Override
    public OutputStream getOutputStream() {
        return output;
    }

    void open() throws IOException {
        BluetoothGatt created;
        synchronized (lock) {
            if (closed) {
                throw new IOException("Transport BLE fermé");
            }
            created = device.connectGatt(context, false, callback);
            if (created == null) {
                throw new IOException("Connexion BLE impossible");
            }
            gatt = created;
            await(() -> connected, CONNECT_TIMEOUT_MS, "Connexion BLE trop longue");
        }
        if (!created.discoverServices()) {
            throw new IOException("Découverte des services BLE refusée");
        }
        synchronized (lock) {
            await(() -> servicesDiscovered, DISCOVERY_TIMEOUT_MS, "Services BLE introuvables");
        }
        selectCharacteristics(created);
        enableNotifications(created);
    }

    private void selectCharacteristics(BluetoothGatt g) throws IOException {
        BluetoothGattCharacteristic pairChar = null;
        BluetoothGattCharacteristic pairWrite = null;
        BluetoothGattCharacteristic pairNotify = null;
        List<BluetoothGattService> services = g.getServices();
        if (services == null || services.isEmpty()) {
            throw new IOException("Aucun service BLE");
        }
        for (BluetoothGattService service : services) {
            BluetoothGattCharacteristic serviceWrite = null;
            BluetoothGattCharacteristic serviceNotify = null;
            for (BluetoothGattCharacteristic c : service.getCharacteristics()) {
                int p = c.getProperties();
                boolean writable = (p & (BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0;
                boolean notifiable = (p & (BluetoothGattCharacteristic.PROPERTY_NOTIFY
                        | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0;
                if (writable && notifiable) {
                    pairChar = c;
                    break;
                }
                if (writable && serviceWrite == null) {
                    serviceWrite = c;
                }
                if (notifiable && serviceNotify == null) {
                    serviceNotify = c;
                }
            }
            if (pairChar != null) {
                break;
            }
            if (pairWrite == null && serviceWrite != null && serviceNotify != null) {
                pairWrite = serviceWrite;
                pairNotify = serviceNotify;
            }
        }
        if (pairChar != null) {
            writeChar = pairChar;
            notifyChar = pairChar;
        } else if (pairWrite != null) {
            writeChar = pairWrite;
            notifyChar = pairNotify;
        } else {
            throw new IOException("Caractéristique BLE ELM327 introuvable");
        }
        useNoResponse = (writeChar.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0;
        writeChar.setWriteType(useNoResponse
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
    }

    private void enableNotifications(BluetoothGatt g) throws IOException {
        if (!g.setCharacteristicNotification(notifyChar, true)) {
            throw new IOException("Notifications BLE refusées");
        }
        BluetoothGattDescriptor descriptor = notifyChar.getDescriptor(CCCD);
        if (descriptor == null) {
            return;
        }
        boolean indicate = (notifyChar.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0
                && (notifyChar.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0;
        synchronized (lock) {
            descriptorDone = false;
            descriptorStatus = BluetoothGatt.GATT_FAILURE;
        }
        descriptor.setValue(indicate
                ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        if (!g.writeDescriptor(descriptor)) {
            throw new IOException("Activation des notifications BLE refusée");
        }
        synchronized (lock) {
            // Some clones omit the descriptor-write callback; proceed after a short wait.
            try {
                await(() -> descriptorDone, 1500L, "Activation des notifications BLE trop longue");
            } catch (IOException e) {
                if (closed) {
                    throw e;
                }
            }
            if (descriptorDone && descriptorStatus != BluetoothGatt.GATT_SUCCESS) {
                throw new IOException("Activation des notifications BLE en échec");
            }
        }
    }

    private void send(byte[] b, int off, int len) throws IOException {
        synchronized (lock) {
            if (closed || gatt == null || writeChar == null) {
                throw new IOException("Transport BLE fermé");
            }
            int offset = 0;
            while (offset < len) {
                int count = Math.min(MAX_CHUNK, len - offset);
                byte[] chunk = Arrays.copyOfRange(b, off + offset, off + offset + count);
                writeChunkLocked(chunk);
                offset += count;
            }
        }
    }

    private void writeChunkLocked(byte[] chunk) throws IOException {
        writeDone = false;
        writeOk = false;
        writeChar.setValue(chunk);
        if (!gatt.writeCharacteristic(writeChar)) {
            throw new IOException("Écriture BLE refusée");
        }
        if (useNoResponse) {
            return;
        }
        await(() -> writeDone, OP_TIMEOUT_MS, "Écriture BLE sans réponse");
        if (!writeOk) {
            throw new IOException("Écriture BLE en échec");
        }
    }

    private void handleNotification(BluetoothGattCharacteristic characteristic) {
        handleNotification(characteristic == null ? null : characteristic.getValue());
    }

    private void handleNotification(byte[] value) {
        if (value == null || value.length == 0) {
            return;
        }
        synchronized (lock) {
            for (byte b : value) {
                rx.add(b);
            }
            lock.notifyAll();
        }
    }

    private void await(Condition condition, long timeoutMs, String message) throws IOException {
        long deadline = System.nanoTime() + timeoutMs * 1000000L;
        while (!condition.ok()) {
            if (closed) {
                throw new IOException("Connexion BLE perdue");
            }
            long remainingNs = deadline - System.nanoTime();
            if (remainingNs <= 0) {
                throw new IOException(message);
            }
            try {
                lock.wait(remainingNs / 1000000L, (int) (remainingNs % 1000000L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrompu", e);
            }
        }
    }

    @Override
    public void close() {
        BluetoothGatt toClose;
        synchronized (lock) {
            closed = true;
            toClose = gatt;
            gatt = null;
            writeChar = null;
            notifyChar = null;
            connected = false;
            lock.notifyAll();
        }
        if (toClose != null) {
            try {
                toClose.disconnect();
            } catch (Exception ignored) {
            }
            try {
                toClose.close();
            } catch (Exception ignored) {
            }
        }
    }

    private interface Condition {
        boolean ok();
    }
}
