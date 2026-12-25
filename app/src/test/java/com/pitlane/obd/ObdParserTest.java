package com.pitlane.obd;

import com.pitlane.model.MonitorStatus;
import com.pitlane.model.ObdPid;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ObdParserTest {
    @Test
    public void parsesRpmAndSpeedWithEchoAndSearchLine() {
        assertEquals(1726f, ObdParser.parsePid(ObdPid.RPM,
                "010C\rSEARCHING...\r41 0C 1A F8\r\r>"), 0.01f);
        assertEquals(1726f, ObdParser.parsePid(ObdPid.RPM, "41 0C 1A F8"), 0.01f);
        assertEquals(60f, ObdParser.parsePid(ObdPid.SPEED, "41 0D 3C\r>"), 0.01f);
        assertEquals(0f, ObdParser.parsePid(ObdPid.SPEED, "41 0D 00"), 0.01f);
    }

    @Test
    public void parsesSecondaryPids() {
        assertEquals(83f, ObdParser.parsePid(ObdPid.COOLANT, "41 05 7B"), 0.01f);
        assertEquals(-40f, ObdParser.parsePid(ObdPid.COOLANT, "41 05 00"), 0.01f);
        assertEquals(90f, ObdParser.parsePid(ObdPid.OIL_TEMP, "41 5C 82"), 0.01f);
        assertEquals(-40f, ObdParser.parsePid(ObdPid.OIL_TEMP, "41 5C 00"), 0.01f);
        assertTrue(Float.isNaN(ObdParser.parsePid(ObdPid.OIL_TEMP, "NO DATA\r>")));
        assertEquals(25f, ObdParser.parsePid(ObdPid.INTAKE_TEMP, "41 0F 41"), 0.01f);
        assertEquals(50.2f, ObdParser.parsePid(ObdPid.LOAD, "41 04 80"), 0.01f);
        assertEquals(100f, ObdParser.parsePid(ObdPid.THROTTLE, "41 11 FF"), 0.01f);
        assertEquals(14.52f, ObdParser.parsePid(ObdPid.MAF, "41 10 05 AC"), 0.01f);
        assertEquals(13.9f, ObdParser.parsePid(ObdPid.VOLTAGE, "13.9V\r>"), 0.001f);
        assertEquals(12.4f, ObdParser.parseVoltage("12.4V"), 0.001f);
        assertEquals(101f, ObdParser.parsePid(ObdPid.MAP, "41 0B 65"), 0.01f);
        assertEquals(10f, ObdParser.parsePid(ObdPid.TIMING_ADVANCE, "41 0E 94"), 0.01f);
        assertEquals(-64f, ObdParser.parsePid(ObdPid.TIMING_ADVANCE, "41 0E 00"), 0.01f);
        assertEquals(0f, ObdParser.parsePid(ObdPid.FUEL_TRIM_SHORT, "41 06 80"), 0.01f);
        assertEquals(12.5f, ObdParser.parsePid(ObdPid.FUEL_TRIM_SHORT, "41 06 90"), 0.01f);
        assertEquals(-3.125f, ObdParser.parsePid(ObdPid.FUEL_TRIM_LONG, "41 07 7C"), 0.01f);
        assertEquals(50.2f, ObdParser.parsePid(ObdPid.FUEL_LEVEL, "41 2F 80"), 0.05f);
    }

    @Test
    public void toleratesCanHeadersNumberedFramesAndCompactHex() {
        // 3-hex CAN header token (7E8) is skipped; length byte 04 is tolerated before 41.
        assertEquals(60f, ObdParser.parsePid(ObdPid.SPEED, "7E8 03 41 0D 3C"), 0.01f);
        assertEquals(1726f, ObdParser.parsePid(ObdPid.RPM, "0: 41 0C 1A F8"), 0.01f);
        assertEquals(1726f, ObdParser.parsePid(ObdPid.RPM, "410C1AF8"), 0.01f);
    }

    @Test
    public void missingOrGarbageResponsesGiveNaN() {
        assertTrue(Float.isNaN(ObdParser.parsePid(ObdPid.RPM, "NO DATA\r>")));
        assertTrue(Float.isNaN(ObdParser.parsePid(ObdPid.RPM, "41 0C 1A")));
        assertTrue(Float.isNaN(ObdParser.parsePid(ObdPid.RPM, null)));
        assertTrue(Float.isNaN(ObdParser.parsePid(ObdPid.VOLTAGE, "NO DATA")));
        assertTrue(Float.isNaN(ObdParser.parsePid(ObdPid.SPEED, "41 0D")));
    }

    @Test
    public void decodesSupportedMask() {
        // Bit 20 = PID 0x0C (RPM), bit 12 = PID 0x14, bit 0 = PID 0x20.
        int mask = ObdParser.parseSupportedMask("41 00 00 10 00 01\r>");
        assertEquals(0x00100001, mask);
        assertTrue(ObdParser.isPidSupported(mask, 0x0C));
        assertFalse(ObdParser.isPidSupported(mask, 0x0D));
        assertTrue(ObdParser.isPidSupported(mask, 0x20));
        assertFalse(ObdParser.isPidSupported(mask, 0x21));
        assertFalse(ObdParser.isPidSupported(mask, 0x00));
    }

    @Test
    public void zeroMaskMeansNothingSupported() {
        assertEquals(0, ObdParser.parseSupportedMask("NO DATA"));
        assertFalse(ObdParser.isPidSupported(0, 0x0C));
        assertFalse(ObdParser.hasMonitorStatus("NO DATA"));
    }

    @Test
    public void decodesSecondSupportedMaskForPidsAbove20() {
        // 0120 bitmap: PID 0x41 is bit 31, PID 0x5C (oil temperature) is bit 4.
        int mask = ObdParser.parseSupportedMask("41 20 00 00 00 10\r>", 0x20);
        assertEquals(0x00000010, mask);
        assertTrue(ObdParser.isPidSupported(mask, ObdPid.OIL_TEMP.getPid() - 0x40));
        assertFalse(ObdParser.isPidSupported(mask, 0x5B - 0x40));
        assertEquals(0, ObdParser.parseSupportedMask("NO DATA", 0x20));
    }

    @Test
    public void decodesTroubleCodesAcrossFramesWithoutPaddingOrDuplicates() {
        List<String> codes = ObdParser.parseTroubleCodes(
                "43 01 33 00 00 00 00\r\r>");
        assertEquals(Arrays.asList("P0133"), codes);

        codes = ObdParser.parseTroubleCodes(
                "43 01 33 01 28 03 00\r43 01 33 44 20 C1 00");
        assertEquals(Arrays.asList("P0133", "P0128", "P0300", "C0420", "U0100"), codes);

        // Multi-frame CAN answer (ELM "0:", "1:" line numbers).
        codes = ObdParser.parseTroubleCodes(
                "0: 43 01 33 44 20 C1 00\r1: 01 28 00 00 00 00 00");
        assertEquals(Arrays.asList("P0133", "C0420", "U0100", "P0128"), codes);

        assertTrue(ObdParser.parseTroubleCodes("43 00 00 00 00 00 00").isEmpty());
        assertTrue(ObdParser.parseTroubleCodes("NO DATA").isEmpty());
    }

    @Test
    public void parsesPendingAndPermanentCodes() {
        assertEquals(Arrays.asList("P0171"),
                ObdParser.parseTroubleCodes("47 01 71 00 00 00 00\r", 0x47));
        assertEquals(Arrays.asList("P0300", "P0133"),
                ObdParser.parseTroubleCodes("4A 03 00 01 33 00 00", 0x4A));
        assertTrue(ObdParser.parseTroubleCodes("47 00 00 00 00 00 00", 0x47).isEmpty());
        assertTrue(ObdParser.parseTroubleCodes("NO DATA", 0x47).isEmpty());
    }

    @Test
    public void parsesVinAcrossFrames() {
        String raw = "0: 49 02 01 31 44 34 47\r1: 50 30 30 52 35 35\r"
                + "2: 42 31 32 33 34 35\r3: 36 00 00 00 00 00 00\r";
        assertEquals("1D4GP00R55B123456", ObdParser.parseVin(raw));
        String repeatedHeaders = "49 02 01 57 50 30\r49 02 02 5A 5A 5A 39\r"
                + "49 02 03 39 5A 53 53\r49 02 04 36 33 37 32\r49 02 05 35 34";
        assertEquals("WP0ZZZ99ZSS637254", ObdParser.parseVin(repeatedHeaders));
        assertNull(ObdParser.parseVin("NO DATA"));
        assertNull(ObdParser.parseVin("49 02 01 31 44 34"));
    }

    @Test
    public void decodesDtcCategories() {
        assertEquals("P0123", ObdParser.decodeDtc(0x01, 0x23));
        assertEquals("C1234", ObdParser.decodeDtc(0x52, 0x34));
        assertEquals("B0000", ObdParser.decodeDtc(0x80, 0x00));
        assertEquals("U3ABC", ObdParser.decodeDtc(0xFA, 0xBC));
    }

    @Test
    public void decodesMilAndCount() {
        String raw = "41 01 82 07 65 00";
        assertTrue(ObdParser.isMilOn(raw));
        assertEquals(2, ObdParser.parseDtcCount(raw));
        String off = "41 01 00 07 65 00";
        assertFalse(ObdParser.isMilOn(off));
        assertEquals(0, ObdParser.parseDtcCount(off));
    }

    @Test
    public void decodesSparkIgnitionReadiness() {
        // Common: all 3 available and complete (B=0x07).
        // Spark monitors: CAT(bit0), EVAP(bit2), O2(bit5), O2 heater(bit6), EGR(bit7) available.
        // Incomplete: EVAP (D bit2) and EGR (D bit7) => D=0x84.
        String raw = "41 01 00 07 E5 84";
        MonitorStatus status = ObdParser.parseMonitors(raw);
        assertNotNull(status);
        assertFalse(status.diesel);
        assertEquals(8, status.totalCount);
        assertEquals(6, status.readyCount);
        assertEquals(Arrays.asList("EVAP", "EGR/VVT"), status.notReady);
    }

    @Test
    public void decodesDieselReadiness() {
        // B=0x09: compression ignition, misfire + components available & complete.
        // C=0x69: NMHC (bit0), boost (bit3), exhaust sensor (bit5), PM filter (bit6).
        // D=0x08: boost monitor not complete.
        MonitorStatus status = ObdParser.parseMonitors("41 01 00 09 69 08");
        assertNotNull(status);
        assertTrue(status.diesel);
        assertEquals(5, status.totalCount);
        assertEquals(4, status.readyCount);
        assertEquals(Arrays.asList("Pression suralim."), status.notReady);
    }

    @Test
    public void detectsAdapterErrorsAndServiceAck() {
        assertTrue(ObdParser.isAdapterError("UNABLE TO CONNECT\r>"));
        assertTrue(ObdParser.isAdapterError("CAN ERROR"));
        assertTrue(ObdParser.isAdapterError("BUS INIT: ...ERROR"));
        assertFalse(ObdParser.isAdapterError("41 0C 1A F8"));
        assertFalse(ObdParser.isAdapterError("NO DATA"));
        assertTrue(ObdParser.isServiceAck("44\r\r>", 0x44));
        assertFalse(ObdParser.isServiceAck("NO DATA", 0x44));
        assertFalse(ObdParser.isServiceAck("7F 04 22", 0x44));
    }
}
