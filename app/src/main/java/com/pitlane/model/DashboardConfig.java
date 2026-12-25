package com.pitlane.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** User-selected dashboard tiles and optional trip page; the RPM/speed page stays fixed. */
public final class DashboardConfig {
    public static final int MAX_TILES_PER_PAGE = 7;
    private static final ObdPid[] SELECTABLE = {
            ObdPid.COOLANT, ObdPid.INTAKE_TEMP, ObdPid.LOAD, ObdPid.THROTTLE, ObdPid.VOLTAGE,
            ObdPid.MAF, ObdPid.OIL_TEMP, ObdPid.MAP, ObdPid.TIMING_ADVANCE,
            ObdPid.FUEL_TRIM_SHORT, ObdPid.FUEL_TRIM_LONG, ObdPid.FUEL_LEVEL
    };

    private final List<ObdPid> tiles;
    private final boolean showTrip;

    public DashboardConfig(List<ObdPid> tiles, boolean showTrip) {
        Set<ObdPid> unique = new LinkedHashSet<>();
        for (ObdPid pid : tiles) {
            if (pid != null) {
                unique.add(pid);
            }
        }
        this.tiles = Collections.unmodifiableList(new ArrayList<>(unique));
        this.showTrip = showTrip;
    }

    public static DashboardConfig defaults() {
        return new DashboardConfig(Arrays.asList(SELECTABLE), true);
    }

    public static ObdPid[] selectableTiles() {
        return SELECTABLE.clone();
    }

    public static DashboardConfig decode(String csv, boolean showTrip, boolean hasStored) {
        if (!hasStored) {
            return defaults();
        }
        List<ObdPid> parsed = new ArrayList<>();
        if (csv != null && !csv.trim().isEmpty()) {
            for (String token : csv.split(",")) {
                String name = token.trim();
                if (name.isEmpty()) {
                    continue;
                }
                try {
                    ObdPid pid = ObdPid.valueOf(name.toUpperCase(Locale.US));
                    if (isSelectable(pid)) {
                        parsed.add(pid);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return new DashboardConfig(parsed, showTrip);
    }

    public String encodeTiles() {
        StringBuilder csv = new StringBuilder();
        for (ObdPid pid : tiles) {
            if (csv.length() > 0) {
                csv.append(',');
            }
            csv.append(pid.name());
        }
        return csv.toString();
    }

    private static boolean isSelectable(ObdPid pid) {
        for (ObdPid candidate : SELECTABLE) {
            if (candidate == pid) {
                return true;
            }
        }
        return false;
    }

    public List<ObdPid> getTiles() {
        return tiles;
    }

    public boolean isShowTrip() {
        return showTrip;
    }

    public int getTilePageCount() {
        return (tiles.size() + MAX_TILES_PER_PAGE - 1) / MAX_TILES_PER_PAGE;
    }

    public int getPageCount() {
        return 1 + getTilePageCount() + (showTrip ? 1 : 0);
    }

    /** Page 0 is the fixed gauge; tile pages follow; the optional trip page is last. */
    public List<ObdPid> tilesOnPage(int page) {
        if (page < 1 || page > getTilePageCount()) {
            return Collections.emptyList();
        }
        int start = (page - 1) * MAX_TILES_PER_PAGE;
        int end = Math.min(start + MAX_TILES_PER_PAGE, tiles.size());
        return tiles.subList(start, end);
    }

    public boolean isTripPage(int page) {
        return showTrip && page == getPageCount() - 1;
    }
}
