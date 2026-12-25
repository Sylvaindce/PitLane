package com.pitlane.model;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CsvLoggerTest {
    @Test
    public void writesHeaderOnceAndAppendsRowsWithEmptyMissingCells() throws Exception {
        File file = File.createTempFile("pitlane", ".csv");
        assertTrue(file.delete());
        try {
            VehicleData first = new VehicleData();
            first.set(ObdPid.RPM, 1726f);
            first.set(ObdPid.COOLANT, 83f);
            VehicleData second = new VehicleData();
            second.set(ObdPid.RPM, 900f);

            CsvLogger logger = new CsvLogger(file);
            logger.append(first, 1000L);
            logger.close();
            CsvLogger reopened = new CsvLogger(file);
            reopened.append(second, 2000L);
            reopened.close();

            BufferedReader reader = new BufferedReader(new FileReader(file));
            String header = reader.readLine();
            String row1 = reader.readLine();
            String row2 = reader.readLine();
            reader.close();
            assertTrue(header.startsWith("time_ms,rpm,speed,"));
            assertTrue(row1.startsWith("1000,1726.00,"));
            assertTrue(row1.contains(",83.00,"));
            assertTrue(row2.startsWith("2000,900.00,"));
            assertFalse(row2.contains("83.00"));
            assertEquals(header.split(",", -1).length - 1, row2.split(",", -1).length - 1);
        } finally {
            assertTrue(file.delete());
        }
    }
}
