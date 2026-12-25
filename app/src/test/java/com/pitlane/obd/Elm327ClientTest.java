package com.pitlane.obd;

import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class Elm327ClientTest {
    @Test
    public void initializeSendsExpectedAtSequence() throws IOException {
        FakeElm elm = new FakeElm();
        elm.reply("ATZ", "\rELM327 v1.5\r");
        for (String ok : new String[]{"ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"}) {
            elm.reply(ok, ok + "\rOK\r");
        }
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        client.initialize();
        assertEquals(Arrays.asList("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"), elm.commands);
    }

    @Test
    public void requestReadsUpToPromptAndIsReusable() throws IOException {
        FakeElm elm = new FakeElm();
        elm.reply("010C", "41 0C 1A F8\r\r");
        elm.reply("0100", "SEARCHING...\r41 00 BE 3F A8 13\r\r");
        elm.reply("ATRV", "13.9V\r");
        Elm327Client client = new Elm327Client(elm.in(), elm.out());

        String rpm = client.request("010C", 500);
        assertEquals("41 0C 1A F8\r\r", rpm);
        String rgb = client.request("0100", 500);
        assertTrue(rgb.contains("41 00 BE 3F A8 13"));
        String voltage = client.request("ATRV", 500);
        assertEquals("13.9V\r", voltage);
        assertEquals(Arrays.asList("010C", "0100", "ATRV"), elm.commands);
    }

    @Test
    public void ignoresStaleBytesBeforeSending() throws IOException {
        FakeElm elm = new FakeElm();
        elm.injectStale("garbage\r>");
        elm.reply("010D", "41 0D 3C\r");
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        assertEquals("41 0D 3C\r", client.request("010D", 500));
    }

    @Test
    public void timesOutWithoutPrompt() throws IOException {
        FakeElm elm = new FakeElm();
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        long start = System.nanoTime();
        try {
            client.request("0100", 60);
            fail("Expected timeout");
        } catch (Elm327Client.TimeoutException expected) {
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            assertTrue("timeout fired too early: " + elapsedMs, elapsedMs >= 50);
            assertTrue("timeout fired too late: " + elapsedMs, elapsedMs < 2000);
        }
    }

    @Test
    public void requestWithRetryRetriesOnceOnTimeout() throws IOException {
        FakeElm elm = new FakeElm();
        elm.reply("0100", null); // first attempt: silence
        elm.reply("0100", "41 00 BE 3F A8 13\r");
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        String reply = client.requestWithRetry("0100", 40);
        assertTrue(reply.contains("41 00 BE 3F A8 13"));
        assertEquals(Arrays.asList("0100", "0100"), elm.commands);
    }

    @Test
    public void initializeFailsWhenAdapterDoesNotAcknowledge() throws IOException {
        FakeElm elm = new FakeElm();
        elm.reply("ATZ", "\rELM327 v1.5\r");
        elm.reply("ATE0", "ATE0\r?\r");
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        try {
            client.initialize();
            fail("Expected IOException");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("ATE0"));
        }
    }

    @Test
    public void closedClientRefusesRequests() throws IOException {
        FakeElm elm = new FakeElm();
        Elm327Client client = new Elm327Client(elm.in(), elm.out());
        client.close();
        try {
            client.request("010C", 100);
            fail("Expected IOException");
        } catch (Elm327Client.TimeoutException unexpected) {
            fail("Closed client must not time out");
        } catch (IOException expected) {
            // expected
        }
    }
}
