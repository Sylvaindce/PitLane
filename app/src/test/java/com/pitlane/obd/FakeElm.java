package com.pitlane.obd;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * In-memory ELM327: writing a command ending with CR queues that command's next scripted
 * reply (null = silence, so the client hits its timeout).
 */
final class FakeElm {
    final List<String> commands = new ArrayList<>();
    private final Map<String, Deque<String>> scripted = new HashMap<>();
    private final Deque<Integer> rx = new ArrayDeque<>();
    private final ByteArrayOutputStream tx = new ByteArrayOutputStream();

    void reply(String command, String response) {
        Deque<String> queue = scripted.get(command);
        if (queue == null) {
            queue = new ArrayDeque<>();
            scripted.put(command, queue);
        }
        queue.add(response == null ? NO_REPLY : response);
    }

    void injectStale(String text) {
        push(text);
    }

    InputStream in() {
        return new InputStream() {
            @Override
            public int available() {
                return rx.size();
            }

            @Override
            public int read() {
                Integer value = rx.poll();
                return value == null ? -1 : value;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (rx.isEmpty()) {
                    return -1;
                }
                int count = Math.min(len, rx.size());
                for (int i = 0; i < count; i++) {
                    b[off + i] = (byte) (int) rx.poll();
                }
                return count;
            }
        };
    }

    OutputStream out() {
        return new OutputStream() {
            @Override
            public void write(int b) {
                if (b == '\r') {
                    String command = new String(tx.toByteArray(), StandardCharsets.US_ASCII);
                    tx.reset();
                    commands.add(command);
                    Deque<String> queue = scripted.get(command);
                    String response = queue == null ? null : queue.poll();
                    if (response != null && response != NO_REPLY) {
                        push(response + ">");
                    }
                } else {
                    tx.write(b);
                }
            }
        };
    }

    private void push(String text) {
        for (int i = 0; i < text.length(); i++) {
            rx.add((int) text.charAt(i));
        }
    }

    // Sentinel stored in the scripted queue; ArrayDeque refuses null elements.
    private static final String NO_REPLY = "\u0000NO_REPLY";
}
