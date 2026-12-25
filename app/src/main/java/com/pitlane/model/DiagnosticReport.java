package com.pitlane.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Result of a Mode 03/07/0A + PID 0101 + Mode 09 VIN diagnostic read. */
public final class DiagnosticReport {
    public final boolean milKnown;
    public final boolean milOn;
    public final int codeCount;
    public final List<String> codes;
    /** {@code null} when the vehicle did not answer PID 0101. */
    public final MonitorStatus monitors;
    public final List<String> pendingCodes;
    public final List<String> permanentCodes;
    /** {@code null} when the vehicle did not answer 0902. */
    public final String vin;

    public DiagnosticReport(boolean milKnown, boolean milOn, int codeCount,
                            List<String> codes, MonitorStatus monitors) {
        this(milKnown, milOn, codeCount, codes, monitors,
                Collections.<String>emptyList(), Collections.<String>emptyList(), null);
    }

    public DiagnosticReport(boolean milKnown, boolean milOn, int codeCount,
                            List<String> codes, MonitorStatus monitors,
                            List<String> pendingCodes, List<String> permanentCodes, String vin) {
        this.milKnown = milKnown;
        this.milOn = milOn;
        this.codeCount = codeCount;
        this.codes = Collections.unmodifiableList(new ArrayList<>(codes));
        this.monitors = monitors;
        this.pendingCodes = Collections.unmodifiableList(new ArrayList<>(pendingCodes));
        this.permanentCodes = Collections.unmodifiableList(new ArrayList<>(permanentCodes));
        this.vin = vin;
    }
}
