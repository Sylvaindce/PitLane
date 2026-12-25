package com.pitlane.model;

/** Live parameters polled from the car, in dashboard order. */
public enum ObdPid {
    RPM("010C", 0x0C, 2, "RÉGIME", "tr/min"),
    SPEED("010D", 0x0D, 1, "VITESSE", "km/h"),
    COOLANT("0105", 0x05, 1, "LIQ. REFROID.", "°C"),
    INTAKE_TEMP("010F", 0x0F, 1, "AIR ADMIS", "°C"),
    LOAD("0104", 0x04, 1, "CHARGE", "%"),
    THROTTLE("0111", 0x11, 1, "PAPILLON", "%"),
    VOLTAGE("ATRV", -1, 0, "BATTERIE", "V"),
    MAF("0110", 0x10, 2, "DÉBIT D'AIR", "g/s"),
    OIL_TEMP("015C", 0x5C, 1, "HUILE MOTEUR", "°C");

    private final String command;
    private final int pid;
    private final int dataBytes;
    private final String label;
    private final String unit;

    ObdPid(String command, int pid, int dataBytes, String label, String unit) {
        this.command = command;
        this.pid = pid;
        this.dataBytes = dataBytes;
        this.label = label;
        this.unit = unit;
    }

    /** ELM327 command sent without the trailing carriage return. */
    public String getCommand() {
        return command;
    }

    /** OBD-II PID number, or -1 for adapter-level measurements (AT commands). */
    public int getPid() {
        return pid;
    }

    public int getDataBytes() {
        return dataBytes;
    }

    public boolean isStandardPid() {
        return pid >= 0;
    }

    public String getLabel() {
        return label;
    }

    public String getUnit() {
        return unit;
    }
}
