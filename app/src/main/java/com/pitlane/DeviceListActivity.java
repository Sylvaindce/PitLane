package com.pitlane;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import com.pitlane.obd.ObdSession;
import com.pitlane.ui.WearUi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lists paired ELM327 adapters and discovers new ones; a tap connects directly. */
public class DeviceListActivity extends Activity {
    private static final int REQ_SCAN = 1;
    private static final int REQ_CONNECT = 2;
    private static final int REQ_ENABLE = 3;

    private BluetoothAdapter adapter;
    private final Map<String, DeviceRow> rows = new LinkedHashMap<>();
    private DeviceAdapter deviceAdapter;
    private TextView statusView;
    private Button actionButton;
    private boolean scanning;
    private boolean receiverRegistered;
    private boolean startScanAfterConnect;
    private boolean startScanAfterEnable;
    private String statusOverride;
    private String pendingBondAddress;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(action)) {
                scanning = true;
                updateUi();
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                scanning = false;
                statusOverride = getString(rows.isEmpty()
                        ? R.string.status_no_devices : R.string.status_search_finished);
                updateUi();
            } else if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                onDeviceFound(intent);
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                onBondStateChanged(intent);
            } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                if (state == BluetoothAdapter.STATE_ON) {
                    statusOverride = null;
                    scanning = false;
                    refreshBonded();
                } else if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                    scanning = false;
                    statusOverride = null;
                }
                updateUi();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WearUi.enterFullscreen(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_device_list);

        adapter = BluetoothAdapter.getDefaultAdapter();
        statusView = (TextView) findViewById(R.id.device_status);
        actionButton = (Button) findViewById(R.id.button_action);
        Button backButton = (Button) findViewById(R.id.button_back);
        ListView listView = (ListView) findViewById(R.id.device_list);
        deviceAdapter = new DeviceAdapter();
        listView.setAdapter(deviceAdapter);
        listView.setOnItemClickListener((parent, view, position, id) -> onDeviceClicked(deviceAdapter.getItem(position)));

        actionButton.setOnClickListener(v -> onActionClicked());
        backButton.setOnClickListener(v -> finish());
        updateUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(BluetoothDevice.ACTION_FOUND);
            filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
            filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(receiver, filter);
            }
            receiverRegistered = true;
        }
        refreshBonded();
        if (adapter != null && Build.VERSION.SDK_INT >= 31 && !BluetoothPermissions.hasConnect(this)) {
            requestPermissionsCompat(BluetoothPermissions.neededForConnect(), REQ_CONNECT);
        } else {
            maybeFinishBond();
        }
        updateUi();
    }

    @Override
    protected void onStop() {
        if (adapter != null && BluetoothPermissions.hasScan(this)) {
            cancelDiscovery();
        }
        scanning = false;
        if (receiverRegistered) {
            unregisterReceiver(receiver);
            receiverRegistered = false;
        }
        super.onStop();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CONNECT) {
            if (BluetoothPermissions.hasConnect(this)) {
                refreshBonded();
                maybeFinishBond();
                if (startScanAfterConnect) {
                    startScanAfterConnect = false;
                    startScan();
                }
            } else {
                statusOverride = getString(R.string.status_bt_permission);
            }
        } else if (requestCode == REQ_SCAN) {
            if (BluetoothPermissions.hasScan(this)) {
                startScan();
            } else {
                statusOverride = getString(Build.VERSION.SDK_INT >= 31
                        ? R.string.status_scan_permission : R.string.status_location_permission);
            }
        }
        updateUi();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_ENABLE) {
            return;
        }
        boolean scanAfter = startScanAfterEnable;
        startScanAfterEnable = false;
        if (resultCode == RESULT_OK) {
            statusOverride = null;
            refreshBonded();
            if (scanAfter) {
                startScan();
            }
        }
        updateUi();
    }

    private void onActionClicked() {
        if (adapter == null) {
            statusOverride = getString(R.string.status_bt_unavailable);
            updateUi();
            return;
        }
        if (!BluetoothPermissions.hasConnect(this)) {
            startScanAfterConnect = true;
            requestPermissionsCompat(BluetoothPermissions.neededForConnect(), REQ_CONNECT);
            return;
        }
        if (scanning) {
            cancelDiscovery();
            scanning = false;
            statusOverride = null;
            updateUi();
            return;
        }
        startScan();
    }

    private void startScan() {
        if (adapter == null) {
            updateUi();
            return;
        }
        if (!BluetoothPermissions.hasConnect(this)) {
            startScanAfterConnect = true;
            requestPermissionsCompat(BluetoothPermissions.neededForConnect(), REQ_CONNECT);
            return;
        }
        boolean enabled;
        try {
            enabled = adapter.isEnabled();
        } catch (SecurityException e) {
            statusOverride = getString(R.string.status_bt_permission);
            updateUi();
            return;
        }
        if (!enabled) {
            try {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE);
                startScanAfterEnable = true;
            } catch (SecurityException e) {
                statusOverride = getString(R.string.status_bt_permission);
                updateUi();
            }
            return;
        }
        if (!BluetoothPermissions.hasScan(this)) {
            String[] needed = BluetoothPermissions.neededForScan();
            requestPermissionsCompat(needed, REQ_SCAN);
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 31 && !isLocationEnabled()) {
            statusOverride = getString(R.string.status_location_off);
            updateUi();
            return;
        }
        try {
            if (adapter.isDiscovering()) {
                adapter.cancelDiscovery();
            }
            scanning = adapter.startDiscovery();
        } catch (SecurityException e) {
            scanning = false;
        }
        if (scanning) {
            statusOverride = null;
        } else {
            statusOverride = getString(R.string.status_scan_failed);
        }
        updateUi();
    }

    private void requestPermissionsCompat(String[] permissions, int requestCode) {
        if (Build.VERSION.SDK_INT >= 23 && permissions.length > 0) {
            requestPermissions(permissions, requestCode);
        }
    }

    private void onDeviceClicked(DeviceRow row) {
        if (row == null || adapter == null) {
            return;
        }
        if (!BluetoothPermissions.hasConnect(this)) {
            requestPermissionsCompat(BluetoothPermissions.neededForConnect(), REQ_CONNECT);
            return;
        }
        BluetoothDevice device;
        int bondState;
        try {
            device = adapter.getRemoteDevice(row.address);
            bondState = device.getBondState();
        } catch (IllegalArgumentException | SecurityException e) {
            statusOverride = getString(R.string.status_bt_permission);
            updateUi();
            return;
        }
        if (bondState == BluetoothDevice.BOND_BONDED) {
            cancelDiscovery();
            connectTo(device);
        } else if (bondState == BluetoothDevice.BOND_BONDING) {
            pendingBondAddress = row.address;
            statusOverride = getString(R.string.status_bonding, row.name);
            updateUi();
        } else {
            cancelDiscovery();
            scanning = false;
            pendingBondAddress = row.address;
            statusOverride = getString(R.string.status_bonding, row.name);
            boolean started = false;
            try {
                started = device.createBond();
            } catch (SecurityException e) {
                statusOverride = getString(R.string.status_bt_permission);
            }
            if (!started) {
                pendingBondAddress = null;
                if (statusOverride == null || !statusOverride.equals(getString(R.string.status_bt_permission))) {
                    statusOverride = getString(R.string.status_bond_failed);
                }
            }
            updateUi();
        }
    }

    private void onDeviceFound(Intent intent) {
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device == null) {
            return;
        }
        String address;
        String name;
        boolean bonded;
        try {
            address = device.getAddress();
            name = device.getName();
            bonded = device.getBondState() == BluetoothDevice.BOND_BONDED;
        } catch (SecurityException e) {
            return;
        }
        if (address == null || name == null || name.trim().isEmpty()) {
            return;
        }
        DeviceRow row = rows.get(address);
        if (row == null) {
            rows.put(address, new DeviceRow(address, name, bonded));
        } else {
            row.name = name;
            row.bonded = bonded;
        }
        statusOverride = null;
        sortAndNotify();
        updateUi();
    }

    private void onBondStateChanged(Intent intent) {
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device == null) {
            return;
        }
        int bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE);
        String address;
        try {
            address = device.getAddress();
        } catch (SecurityException e) {
            return;
        }
        if (address == null) {
            return;
        }
        DeviceRow row = rows.get(address);
        if (row != null) {
            row.bonded = bondState == BluetoothDevice.BOND_BONDED;
        }
        if (address.equals(pendingBondAddress)) {
            if (bondState == BluetoothDevice.BOND_BONDED) {
                pendingBondAddress = null;
                statusOverride = null;
                cancelDiscovery();
                connectTo(device);
                return;
            } else if (bondState == BluetoothDevice.BOND_NONE) {
                pendingBondAddress = null;
                statusOverride = getString(R.string.status_bond_cancelled);
            }
        }
        sortAndNotify();
        updateUi();
    }

    private void maybeFinishBond() {
        if (pendingBondAddress == null || adapter == null || !BluetoothPermissions.hasConnect(this)) {
            return;
        }
        try {
            BluetoothDevice device = adapter.getRemoteDevice(pendingBondAddress);
            int bondState = device.getBondState();
            if (bondState == BluetoothDevice.BOND_BONDED) {
                pendingBondAddress = null;
                statusOverride = null;
                cancelDiscovery();
                connectTo(device);
            } else if (bondState == BluetoothDevice.BOND_NONE) {
                pendingBondAddress = null;
                statusOverride = getString(R.string.status_bond_cancelled);
            }
        } catch (IllegalArgumentException | SecurityException e) {
            pendingBondAddress = null;
        }
    }

    private void connectTo(BluetoothDevice device) {
        if (!BluetoothPermissions.hasConnect(this)) {
            statusOverride = getString(R.string.status_bt_permission);
            updateUi();
            return;
        }
        String address;
        String name;
        try {
            address = device.getAddress();
            name = device.getName();
        } catch (SecurityException e) {
            statusOverride = getString(R.string.status_bt_permission);
            updateUi();
            return;
        }
        if (address == null || address.isEmpty()) {
            return;
        }
        if (name == null || name.trim().isEmpty()) {
            name = address;
        }
        cancelDiscovery();
        getSharedPreferences("pitlane", MODE_PRIVATE).edit()
                .putString("adapter_mac", address)
                .putString("adapter_name", name)
                .apply();
        ObdSession session = ((PitLaneApp) getApplication()).getSession();
        session.connect(address, name);
        finish();
    }

    private void refreshBonded() {
        if (adapter == null || !BluetoothPermissions.hasConnect(this)) {
            return;
        }
        for (DeviceRow row : rows.values()) {
            row.bonded = false;
        }
        try {
            java.util.Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice device : bonded) {
                    String address = device.getAddress();
                    if (address == null) {
                        continue;
                    }
                    String name = device.getName();
                    if (name == null || name.trim().isEmpty()) {
                        name = address;
                    }
                    DeviceRow row = rows.get(address);
                    if (row == null) {
                        rows.put(address, new DeviceRow(address, name, true));
                    } else {
                        row.name = name;
                        row.bonded = true;
                    }
                }
            }
        } catch (SecurityException e) {
            return;
        }
        sortAndNotify();
    }

    private void sortAndNotify() {
        List<DeviceRow> list = new ArrayList<>(rows.values());
        Collections.sort(list, (a, b) -> {
            if (a.bonded != b.bonded) {
                return a.bonded ? -1 : 1;
            }
            return a.name.compareToIgnoreCase(b.name);
        });
        deviceAdapter.clear();
        deviceAdapter.addAll(list);
        deviceAdapter.notifyDataSetChanged();
    }

    private void cancelDiscovery() {
        if (adapter == null) {
            return;
        }
        try {
            if (BluetoothPermissions.hasScan(this) && adapter.isDiscovering()) {
                adapter.cancelDiscovery();
            }
        } catch (SecurityException ignored) {
        }
    }

    private boolean isLocationEnabled() {
        if (Build.VERSION.SDK_INT >= 28) {
            LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
            return manager != null && manager.isLocationEnabled();
        }
        try {
            int mode = Settings.Secure.getInt(getContentResolver(),
                    Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF);
            return mode != Settings.Secure.LOCATION_MODE_OFF;
        } catch (Exception e) {
            return true;
        }
    }

    private void updateUi() {
        if (statusView == null) {
            return;
        }
        String status;
        String actionText;
        boolean actionEnabled = true;
        if (adapter == null) {
            status = getString(R.string.status_bt_unavailable);
            actionText = getString(R.string.btn_search);
            actionEnabled = false;
        } else if (!BluetoothPermissions.hasConnect(this)) {
            status = getString(R.string.status_bt_permission);
            actionText = getString(R.string.btn_authorize);
        } else {
            boolean enabled;
            try {
                enabled = adapter.isEnabled();
            } catch (SecurityException e) {
                enabled = false;
            }
            if (!enabled) {
                status = getString(R.string.status_bt_off);
                actionText = getString(R.string.btn_enable_bt);
            } else if (scanning) {
                status = getString(R.string.status_searching);
                actionText = getString(R.string.btn_stop);
            } else {
                if (statusOverride != null) {
                    status = statusOverride;
                } else {
                    status = getString(rows.isEmpty()
                            ? R.string.status_pair_hint : R.string.status_pick_hint);
                }
                actionText = getString(R.string.btn_search);
            }
        }
        statusView.setText(status);
        actionButton.setText(actionText);
        actionButton.setEnabled(actionEnabled);
    }

    private static final class DeviceRow {
        final String address;
        String name;
        boolean bonded;

        DeviceRow(String address, String name, boolean bonded) {
            this.address = address;
            this.name = name;
            this.bonded = bonded;
        }
    }

    private final class DeviceAdapter extends ArrayAdapter<DeviceRow> {
        DeviceAdapter() {
            super(DeviceListActivity.this, R.layout.item_device);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = getLayoutInflater().inflate(R.layout.item_device, parent, false);
            }
            DeviceRow row = getItem(position);
            TextView name = (TextView) view.findViewById(R.id.device_name);
            TextView detail = (TextView) view.findViewById(R.id.device_detail);
            if (row != null) {
                name.setText(row.name);
                if (row.bonded) {
                    detail.setText(getString(R.string.device_bonded, row.address));
                    detail.setTextColor(getResources().getColor(R.color.accent));
                } else {
                    detail.setText(R.string.device_unbonded);
                    detail.setTextColor(getResources().getColor(R.color.text_secondary));
                }
            }
            return view;
        }
    }
}
