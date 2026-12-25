package com.pitlane.obd;

import com.pitlane.model.DiagnosticReport;
import com.pitlane.model.ObdPid;
import com.pitlane.model.VehicleData;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ObdPollerTest {
    private static final long TEST_TIMEOUT_MS = 30;

    @Test
    public void threeConsecutiveTimeoutsRaisePollException() throws Exception {
        FakeElm elm = new FakeElm();
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        ObdPoller poller = new ObdPoller(client, Collections.singletonList(ObdPid.RPM),
                Collections.<ObdPid>emptyList(), TEST_TIMEOUT_MS,
                () -> null, () -> false, snapshot -> fail("no data expected"));
        try {
            poller.run();
            fail("Expected PollException");
        } catch (ObdPoller.PollException expected) {
            assertEquals("ELM327 ne répond plus.", expected.getMessage());
        }
        assertEquals(Arrays.asList("010C", "010C", "010C"), elm.commands);
    }

    @Test
    public void readTaskRunsBetweenPollsAndReportsCodes() throws Exception {
        FakeElm elm = new FakeElm();
        elm.reply("010C", "41 0C 1A F8\r");
        elm.reply("0101", "41 01 82 07 65 00\r");
        elm.reply("03", "43 01 33 44 20 C1 00\r");
        elm.reply("07", "47 01 71 00 00 00 00\r");
        elm.reply("0A", "4A 03 00 00 00 00 00\r");
        elm.reply("0902", "0: 49 02 01 31 44 34 47\r1: 50 30 30 52 35 35\r"
                + "2: 42 31 32 33 34 35\r3: 36 00 00 00 00 00 00\r");
        Elm327Client client = new Elm327Client(elm.in(), elm.out());

        final Deque<ObdPoller.Task> tasks = new ArrayDeque<>();
        final DiagnosticReport[] report = new DiagnosticReport[1];
        final String[] readError = new String[1];
        tasks.add(new ObdPoller.Task(ObdPoller.TASK_READ, new ObdSession.DiagnosticsCallback() {
            @Override
            public void onReport(DiagnosticReport r) {
                report[0] = r;
            }

            @Override
            public void onCleared(boolean success, String message) {
                fail("unexpected clear");
            }

            @Override
            public void onError(String message) {
                readError[0] = message;
            }
        }));

        final boolean[] stopped = {false};
        final VehicleData[] published = new VehicleData[1];
        ObdPoller poller = new ObdPoller(client, Collections.singletonList(ObdPid.RPM),
                Collections.<ObdPid>emptyList(), TEST_TIMEOUT_MS,
                () -> tasks.poll(),
                () -> stopped[0],
                snapshot -> {
                    published[0] = snapshot;
                    stopped[0] = true;
                });
        poller.run();

        assertEquals(Arrays.asList("010C", "0101", "03", "07", "0A", "0902"), elm.commands);
        assertNotNull(published[0]);
        assertEquals(1726f, published[0].get(ObdPid.RPM), 0.01f);
        assertNull(readError[0]);
        assertNotNull(report[0]);
        assertTrue(report[0].milKnown);
        assertTrue(report[0].milOn);
        assertEquals(3, report[0].codeCount);
        assertEquals(Arrays.asList("P0133", "C0420", "U0100"), report[0].codes);
        assertNotNull(report[0].monitors);
        assertEquals(7, report[0].monitors.totalCount);
        assertEquals(7, report[0].monitors.readyCount);
        assertEquals(Arrays.asList("P0171"), report[0].pendingCodes);
        assertEquals(Arrays.asList("P0300"), report[0].permanentCodes);
        assertEquals("1D4GP00R55B123456", report[0].vin);
    }

    @Test
    public void noRequestsAfterStop() throws Exception {
        FakeElm elm = new FakeElm();
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        List<ObdPid> fast = Arrays.asList(ObdPid.RPM, ObdPid.SPEED);
        ObdPoller poller = new ObdPoller(client, fast, Collections.<ObdPid>emptyList(),
                TEST_TIMEOUT_MS, () -> null, () -> true,
                snapshot -> fail("no data expected"));
        poller.run();
        assertTrue(elm.commands.isEmpty());
    }
}
