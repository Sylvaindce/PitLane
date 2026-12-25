package com.pitlane;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/** Runtime Bluetooth permissions: split between old Wear 1.x and Android 12+. */
final class BluetoothPermissions {
    private BluetoothPermissions() {
    }

    static boolean hasConnect(Context context) {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        return granted(context, Manifest.permission.BLUETOOTH_CONNECT);
    }

    static boolean hasScan(Context context) {
        if (Build.VERSION.SDK_INT >= 31) {
            return granted(context, Manifest.permission.BLUETOOTH_SCAN)
                    && granted(context, Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return granted(context, Manifest.permission.ACCESS_FINE_LOCATION);
        }
        return true;
    }

    static String[] neededForConnect() {
        return Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_CONNECT}
                : new String[0];
    }

    static String[] neededForScan() {
        if (Build.VERSION.SDK_INT >= 31) {
            return new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
        }
        return new String[0];
    }

    private static boolean granted(Context context, String permission) {
        return Build.VERSION.SDK_INT >= 23
                && context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
}
