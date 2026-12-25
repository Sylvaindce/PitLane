# Keep ELM327 reflection (createInsecureRfcommSocketToServiceRecord) and OBD command classes.
-keep class com.pitlane.obd.** { *; }
-keep class com.pitlane.model.** { *; }

# Bluetooth socket reflection target
-keepclassmembers class * {
    @java.lang.reflect.Method *;
}
-keep class android.bluetooth.BluetoothSocket { *; }
