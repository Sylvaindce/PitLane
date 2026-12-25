package com.pitlane.model;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;

/** Appends one CSV row per snapshot. Canonical metric units, empty cell when a value is missing. */
public final class CsvLogger {
    private static final ObdPid[] COLUMNS = {
            ObdPid.RPM, ObdPid.SPEED, ObdPid.COOLANT, ObdPid.INTAKE_TEMP, ObdPid.LOAD,
            ObdPid.THROTTLE, ObdPid.VOLTAGE, ObdPid.MAF, ObdPid.OIL_TEMP, ObdPid.MAP,
            ObdPid.TIMING_ADVANCE, ObdPid.FUEL_TRIM_SHORT, ObdPid.FUEL_TRIM_LONG, ObdPid.FUEL_LEVEL
    };
    private static final String HEADER = buildHeader();

    private final File file;
    private BufferedWriter writer;

    public CsvLogger(File file) {
        this.file = file;
    }

    public File getFile() {
        return file;
    }

    public void append(VehicleData data, long timestampMs) throws IOException {
        if (writer == null) {
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            boolean empty = !file.exists() || file.length() == 0;
            writer = new BufferedWriter(new FileWriter(file, true));
            if (empty) {
                writer.write(HEADER);
                writer.newLine();
            }
        }
        StringBuilder row = new StringBuilder();
        row.append(timestampMs);
        for (ObdPid pid : COLUMNS) {
            row.append(',');
            float value = data.get(pid);
            if (!Float.isNaN(value)) {
                row.append(String.format(Locale.US, "%.2f", value));
            }
        }
        writer.write(row.toString());
        writer.newLine();
        writer.flush();
    }

    public void close() {
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException ignored) {
            }
            writer = null;
        }
    }

    private static String buildHeader() {
        StringBuilder header = new StringBuilder("time_ms");
        for (ObdPid pid : COLUMNS) {
            header.append(',').append(pid.name().toLowerCase(Locale.US));
        }
        return header.toString();
    }
}
