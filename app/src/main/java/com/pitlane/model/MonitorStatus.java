package com.pitlane.model;

import java.util.Collections;
import java.util.List;

/** Emissions readiness monitors decoded from PID 0101. */
public final class MonitorStatus {
    public final int readyCount;
    public final int totalCount;
    public final boolean diesel;
    public final List<String> notReady;

    public MonitorStatus(int readyCount, int totalCount, boolean diesel, List<String> notReady) {
        this.readyCount = readyCount;
        this.totalCount = totalCount;
        this.diesel = diesel;
        this.notReady = Collections.unmodifiableList(notReady);
    }
}
