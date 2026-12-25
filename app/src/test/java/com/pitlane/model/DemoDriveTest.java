package com.pitlane.model;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DemoDriveTest {
    @Test
    public void demoCycleStaysPlausibleAndPopulatesEveryPid() {
        for (long t = 0; t <= 45000; t += 250) {
            VehicleData data = DemoDrive.frame(t);
            for (ObdPid pid : ObdPid.values()) {
                assertFalse("missing " + pid + " at " + t, Float.isNaN(data.get(pid)));
            }
            float speed = data.get(ObdPid.SPEED);
            float rpm = data.get(ObdPid.RPM);
            float throttle = data.get(ObdPid.THROTTLE);
            float load = data.get(ObdPid.LOAD);
            float coolant = data.get(ObdPid.COOLANT);
            float oil = data.get(ObdPid.OIL_TEMP);
            float voltage = data.get(ObdPid.VOLTAGE);
            assertTrue("speed " + speed, speed >= 0f && speed <= 110f);
            assertTrue("rpm " + rpm, rpm >= 600f && rpm <= 8000f);
            assertTrue("throttle " + throttle, throttle >= 0f && throttle <= 100f);
            assertTrue("load " + load, load >= 0f && load <= 100f);
            assertTrue("coolant " + coolant, coolant >= 60f && coolant <= 95f);
            assertTrue("oil " + oil, oil >= 55f && oil <= 100f);
            assertTrue("voltage " + voltage, voltage >= 12.5f && voltage <= 15f);
        }
    }

    @Test
    public void demoStartsIdlingAndAccelerates() {
        VehicleData start = DemoDrive.frame(0);
        assertTrue(start.get(ObdPid.SPEED) < 1f);
        VehicleData cruise = DemoDrive.frame(20000);
        assertTrue(cruise.get(ObdPid.SPEED) > 80f);
        assertTrue(cruise.get(ObdPid.RPM) > 1500f);
        assertTrue(DemoDrive.frame(20000).get(ObdPid.RPM) == cruise.get(ObdPid.RPM));
    }
}
