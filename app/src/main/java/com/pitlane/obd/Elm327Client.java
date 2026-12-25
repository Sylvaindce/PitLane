package com.pitlane.obd;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Line-oriented ELM327 client. Reads with {@link InputStream#available()} so a command can time
 * out even when the Bluetooth stream does not honour SO_TIMEOUT.
 */
public final class Elm327Client {
    private static final String[] INIT_COMMANDS = {"ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"};
    private static final int MAX_RESPONSE_CHARS = 4096;

    private final InputStream in;
    private final OutputStream out;
    private final byte[] buffer = new byte[256];
    private boolean closed;

    public Elm327Client(InputStream in, OutputStream out) {
        this.in = in;
        this.out = out;
    }

    public void initialize() throws IOException {
        requestWithRetry("ATZ", 3500);
        for (String command : INIT_COMMANDS) {
            String reply = requestWithRetry(command, 1500);
            if (!reply.toUpperCase(Locale.US).contains("OK")) {
                throw new IOException("ELM327: réponse invalide à " + command);
            }
        }
    }

    /** Sends a command (CR is appended) and returns the raw text up to the '>' prompt. */
    public synchronized String request(String command, long timeoutMs) throws IOException {
        if (closed) {
            throw new IOException("Client ELM327 fermé");
        }
        drainInput();
        out.write((command + "\r").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        return readResponse(timeoutMs);
    }

    public String requestWithRetry(String command, long timeoutMs) throws IOException {
        try {
            return request(command, timeoutMs);
        } catch (TimeoutException e) {
            return request(command, timeoutMs);
        }
    }

    public void close() {
        closed = true;
        try {
            in.close();
        } catch (IOException ignored) {
        }
        try {
            out.close();
        } catch (IOException ignored) {
        }
    }

    private void drainInput() throws IOException {
        for (int i = 0; i < 64 && in.available() > 0; i++) {
            int read = in.read(buffer, 0, Math.min(in.available(), buffer.length));
            if (read < 0) {
                break;
            }
        }
    }

    private String readResponse(long timeoutMs) throws IOException {
        StringBuilder response = new StringBuilder();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (true) {
            int available = in.available();
            if (available > 0) {
                int read = in.read(buffer, 0, Math.min(available, buffer.length));
                if (read < 0) {
                    throw new IOException("Connexion fermée");
                }
                for (int i = 0; i < read; i++) {
                    char c = (char) (buffer[i] & 0xFF);
                    if (c == '>') {
                        return response.toString();
                    }
                    if (c != '\0') {
                        response.append(c);
                    }
                    if (response.length() > MAX_RESPONSE_CHARS) {
                        throw new IOException("Réponse ELM327 trop longue");
                    }
                }
            } else {
                if (System.nanoTime() >= deadline) {
                    throw new TimeoutException();
                }
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrompu", e);
                }
            }
        }
    }

    public static final class TimeoutException extends IOException {
        public TimeoutException() {
            super("Délai d'attente ELM327 dépassé");
        }
    }
}
