package com.pitlane.model;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DashboardConfigTest {
    @Test
    public void defaultPreservesEngineAndSensorPages() {
        DashboardConfig config = DashboardConfig.defaults();
        assertEquals(4, config.getPageCount());
        assertEquals(7, config.tilesOnPage(1).size());
        assertEquals(5, config.tilesOnPage(2).size());
        assertTrue(config.tilesOnPage(1).contains(ObdPid.COOLANT));
        assertTrue(config.tilesOnPage(2).contains(ObdPid.FUEL_LEVEL));
        assertTrue(config.isTripPage(3));
        assertFalse(config.isTripPage(2));
        assertTrue(config.tilesOnPage(0).isEmpty());
    }

    @Test
    public void customSelectionPaginatesAndRoundTrips() {
        DashboardConfig config = new DashboardConfig(Arrays.asList(
                ObdPid.MAP, ObdPid.MAP, null, ObdPid.COOLANT), false);
        assertEquals(2, config.getPageCount());
        assertEquals(Arrays.asList(ObdPid.MAP, ObdPid.COOLANT), config.getTiles());
        DashboardConfig decoded = DashboardConfig.decode(config.encodeTiles(), false, true);
        assertEquals(config.getTiles(), decoded.getTiles());
        assertFalse(decoded.isShowTrip());
    }

    @Test
    public void emptySelectionShowsOnlyGaugeAndIgnoresInvalidNames() {
        DashboardConfig empty = DashboardConfig.decode("", false, true);
        assertEquals(1, empty.getPageCount());
        assertTrue(empty.getTiles().isEmpty());
        DashboardConfig fallback = DashboardConfig.decode("NOT_A_PID,RPM,MAP", true, true);
        assertEquals(Arrays.asList(ObdPid.MAP), fallback.getTiles());
        assertEquals(3, fallback.getPageCount());
        assertTrue(fallback.isTripPage(2));
    }
}
