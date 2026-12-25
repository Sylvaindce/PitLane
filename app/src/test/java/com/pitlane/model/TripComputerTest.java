package com.pitlane.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TripComputerTest {
    @Test
    public void accumulatesDistanceFuelAndConsumption() {
        TripComputer trip = new TripComputer();
        VehicleData data = new VehicleData();
        data.set(ObdPid.SPEED, 100f);
        data.set(ObdPid.MAF, 10f);
        trip.update(data, 0L);
        for (int second = 1; second <= 60; second++) {
            trip.update(data, second * 1000L);
        }
        assertEquals(1.667f, trip.getDistanceKm(), 0.002f);
        assertEquals(0.0548f, trip.getFuelLiters(), 0.0005f);
        assertEquals(3.287f, trip.getConsumptionLPer100Km(), 0.02f);
        assertEquals(60000L, trip.getElapsedMs());
    }

    @Test
    public void ignoresGapsAndMissingValuesThenResets() {
        TripComputer trip = new TripComputer();
        VehicleData data = new VehicleData();
        data.set(ObdPid.SPEED, 50f);
        data.set(ObdPid.MAF, Float.NaN);
        trip.update(data, 0L);
        trip.update(data, 1000L);
        assertEquals(0.0139f, trip.getDistanceKm(), 0.001f);
        assertTrue(Float.isNaN(trip.getConsumptionLPer100Km()));

        trip.update(data, 7000L); // 6 s gap: ignored
        assertEquals(0.0139f, trip.getDistanceKm(), 0.001f);

        trip.reset();
        assertEquals(0f, trip.getDistanceKm(), 0f);
        assertEquals(0f, trip.getFuelLiters(), 0f);
        assertEquals(0L, trip.getElapsedMs());
        assertTrue(Float.isNaN(trip.getConsumptionLPer100Km()));
    }
}
