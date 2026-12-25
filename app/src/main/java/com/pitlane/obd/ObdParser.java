package com.pitlane.obd;

import com.pitlane.model.MonitorStatus;
import com.pitlane.model.ObdPid;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decodes ELM327 text responses into OBD-II values, trouble codes and readiness. */
public final class ObdParser {
    private static final Pattern VOLTAGE = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)\\s*V\\b");

    private ObdParser() {
    }

    public static float parsePid(ObdPid pid, String raw) {
        if (pid == ObdPid.VOLTAGE) {
            return parseVoltage(raw);
        }
        byte[] data = extractPidData(raw, pid.getPid(), pid.getDataBytes());
        if (data == null) {
            return Float.NaN;
        }
        int a = data[0] & 0xFF;
        switch (pid) {
            case RPM:
                return (a * 256 + (data[1] & 0xFF)) / 4f;
            case SPEED:
                return a;
            case COOLANT:
            case INTAKE_TEMP:
            case OIL_TEMP:
                return a - 40f;
            case LOAD:
            case THROTTLE:
                return a * 100f / 255f;
            case MAF:
                return (a * 256 + (data[1] & 0xFF)) / 100f;
            case MAP:
                return a;
            case FUEL_LEVEL:
                return a * 100f / 255f;
            case FUEL_TRIM_SHORT:
            case FUEL_TRIM_LONG:
                return (a - 128) * 100f / 128f;
            case TIMING_ADVANCE:
                return a / 2f - 64f;
            default:
                return Float.NaN;
        }
    }

    public static float parseVoltage(String raw) {
        if (raw == null) {
            return Float.NaN;
        }
        Matcher matcher = VOLTAGE.matcher(raw.toUpperCase(Locale.US));
        if (!matcher.find()) {
            return Float.NaN;
        }
        try {
            return Float.parseFloat(matcher.group(1));
        } catch (NumberFormatException e) {
            return Float.NaN;
        }
    }

    /**
     * Decodes the 32-bit "PIDs supported [01-20]" bitmap returned by 0100.
     * Returns 0 when the answer is missing or unreadable.
     */
    public static int parseSupportedMask(String raw) {
        return parseSupportedMask(raw, 0x00);
    }

    /** Same for 0120: pid 0x20 lists PIDs 0x41-0x60 with PID 0x41 in the top bit. */
    public static int parseSupportedMask(String raw, int pid) {
        byte[] data = extractPidData(raw, pid, 4);
        if (data == null) {
            return 0;
        }
        return ((data[0] & 0xFF) << 24) | ((data[1] & 0xFF) << 16)
                | ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
    }

    /** True when {@code pid} (1..0x20) is set in the 0100 support bitmap. */
    public static boolean isPidSupported(int mask, int pid) {
        if (pid < 1 || pid > 0x20) {
            return false;
        }
        return (mask & (1 << (32 - pid))) != 0;
    }

    public static boolean hasMonitorStatus(String raw) {
        return extractPidData(raw, 0x01, 4) != null;
    }

    public static boolean isMilOn(String raw) {
        byte[] data = extractPidData(raw, 0x01, 4);
        return data != null && (data[0] & 0x80) != 0;
    }

    public static int parseDtcCount(String raw) {
        byte[] data = extractPidData(raw, 0x01, 4);
        return data == null ? 0 : data[0] & 0x7F;
    }

    /** Readiness monitors from PID 0101, or {@code null} if unavailable. */
    public static MonitorStatus parseMonitors(String raw) {
        byte[] data = extractPidData(raw, 0x01, 4);
        if (data == null) {
            return null;
        }
        int b = data[1] & 0xFF;
        int c = data[2] & 0xFF;
        int d = data[3] & 0xFF;
        boolean diesel = (b & 0x08) != 0;

        String[] common = {"Ratés", "Carburant", "Composants"};
        int[] commonBits = {0x01, 0x02, 0x04};
        String[] spark = {"Catalyseur", "Catalyseur chauffé", "EVAP", "Air secondaire",
                "Climatisation", "Sonde O2", "Chauffage sonde O2", "EGR/VVT"};
        String[] compression = {"NMHC catal.", "NOx/SCR", null, "Pression suralim.", null,
                "Sonde échapp.", "Filtre à particules", "EGR/VVT"};
        String[] specific = diesel ? compression : spark;

        int total = 0;
        int ready = 0;
        List<String> notReady = new ArrayList<>();
        for (int i = 0; i < commonBits.length; i++) {
            if ((b & commonBits[i]) == 0) {
                continue;
            }
            total++;
            // A completeness bit set to 0 means the monitor has completed.
            if ((b & (commonBits[i] << 4)) == 0) {
                ready++;
            } else {
                notReady.add(common[i]);
            }
        }
        for (int bit = 0; bit < 8; bit++) {
            if (specific[bit] == null || (c & (1 << bit)) == 0) {
                continue;
            }
            total++;
            if ((d & (1 << bit)) == 0) {
                ready++;
            } else {
                notReady.add(specific[bit]);
            }
        }
        return new MonitorStatus(ready, total, diesel, notReady);
    }

    /** Stored DTCs decoded as P0123-style strings, without duplicates or padding. */
    public static List<String> parseTroubleCodes(String raw) {
        return parseTroubleCodes(raw, 0x43);
    }

    /** Pending (07 -> 47) or permanent (0A -> 4A) DTCs; stored codes use the overload above. */
    public static List<String> parseTroubleCodes(String raw, int service) {
        Set<String> codes = new LinkedHashSet<>();
        for (List<Integer> frame : payloadFrames(parseFrames(raw))) {
            int serviceIndex = frame.indexOf(service);
            if (serviceIndex < 0) {
                continue;
            }
            for (int i = serviceIndex + 1; i + 1 < frame.size(); i += 2) {
                int a = frame.get(i);
                int b = frame.get(i + 1);
                if (a == 0 && b == 0) {
                    continue;
                }
                codes.add(decodeDtc(a, b));
            }
        }
        return new ArrayList<>(codes);
    }

    /** 17-character VIN from a 0902 answer ("49 02 01 ..." one or more frames), or null. */
    public static String parseVin(String raw) {
        StringBuilder vin = new StringBuilder();
        for (List<Integer> frame : payloadFrames(parseFrames(raw))) {
            int serviceIndex = frame.indexOf(0x49);
            if (serviceIndex < 0 || serviceIndex + 1 >= frame.size() || frame.get(serviceIndex + 1) != 0x02) {
                continue;
            }
            // Skip the message index byte after 49 02; keep only VIN characters (A-Z, 0-9).
            for (int i = serviceIndex + 3; i < frame.size() && vin.length() < 17; i++) {
                int value = frame.get(i);
                if ((value >= '0' && value <= '9') || (value >= 'A' && value <= 'Z')) {
                    vin.append((char) value);
                }
            }
        }
        return vin.length() == 17 ? vin.toString() : null;
    }

    public static String decodeDtc(int a, int b) {
        char category = "PCBU".charAt((a >> 6) & 0x03);
        return String.format(Locale.US, "%c%X%X%02X", category, (a >> 4) & 0x03, a & 0x0F, b & 0xFF);
    }

    /** True when a response contains the positive reply for a service (e.g. 0x44 after clearing). */
    public static boolean isServiceAck(String raw, int service) {
        for (List<Integer> frame : payloadFrames(parseFrames(raw))) {
            if (frame.contains(service)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isAdapterError(String raw) {
        if (raw == null) {
            return false;
        }
        String text = raw.toUpperCase(Locale.US);
        return text.contains("UNABLE TO CONNECT")
                || text.contains("CAN ERROR")
                || text.contains("BUS ERROR")
                || text.contains("BUS INIT") && text.contains("ERROR")
                || text.contains("DATA ERROR")
                || text.contains("BUFFER FULL")
                || text.contains("FB ERROR")
                || text.contains("RX ERROR");
    }

    private static byte[] extractPidData(String raw, int pid, int length) {
        for (List<Integer> frame : payloadFrames(parseFrames(raw))) {
            for (int i = 0; i + 2 + length <= frame.size(); i++) {
                if (frame.get(i) == 0x41 && frame.get(i + 1) == pid) {
                    byte[] data = new byte[length];
                    for (int j = 0; j < length; j++) {
                        data[j] = (byte) (int) frame.get(i + 2 + j);
                    }
                    return data;
                }
            }
        }
        return null;
    }

    private static final class Frame {
        final boolean numbered;
        final int index;
        final List<Integer> bytes;

        Frame(boolean numbered, int index, List<Integer> bytes) {
            this.numbered = numbered;
            this.index = index;
            this.bytes = bytes;
        }
    }

    private static List<Frame> parseFrames(String raw) {
        List<Frame> frames = new ArrayList<>();
        if (raw == null) {
            return frames;
        }
        String text = raw.toUpperCase(Locale.US);
        for (String rawLine : text.split("\\r\\n|\\r|\\n")) {
            String line = rawLine.trim();
            int prompt = line.indexOf('>');
            if (prompt >= 0) {
                line = line.substring(0, prompt).trim();
            }
            if (line.isEmpty()) {
                continue;
            }
            // ELM327 multiline answers look like "0: 49 02 01 ..." / "1: 47 50 ...".
            boolean numbered = false;
            int index = 0;
            int colon = line.indexOf(':');
            if (colon > 0 && colon <= 2 && isHex(line.substring(0, colon))) {
                numbered = true;
                index = Integer.parseInt(line.substring(0, colon), 16);
                line = line.substring(colon + 1).trim();
            }
            List<Integer> bytes = bytesFromTokens(line);
            if (!bytes.isEmpty()) {
                frames.add(new Frame(numbered, index, bytes));
            }
        }
        return frames;
    }

    private static List<Integer> bytesFromTokens(String line) {
        List<Integer> bytes = new ArrayList<>();
        for (String token : line.split("\\s+")) {
            if (!isHex(token)) {
                continue;
            }
            if (token.length() == 2) {
                bytes.add(Integer.parseInt(token, 16));
            } else if (token.length() > 2 && token.length() % 2 == 0) {
                // Tolerate compact hex such as "410C1AF8"; odd tokens are headers/counters.
                for (int i = 0; i < token.length(); i += 2) {
                    bytes.add(Integer.parseInt(token.substring(i, i + 2), 16));
                }
            }
        }
        return bytes;
    }

    private static boolean isHex(String token) {
        if (token.isEmpty()) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            if (Character.digit(token.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    /** Reassembles ELM327 numbered lines ("0:", "1:", ...) into single payloads. */
    private static List<List<Integer>> payloadFrames(List<Frame> frames) {
        List<List<Integer>> payloads = new ArrayList<>();
        int i = 0;
        while (i < frames.size()) {
            Frame frame = frames.get(i);
            if (!frame.numbered) {
                payloads.add(frame.bytes);
                i++;
                continue;
            }
            List<Integer> group = new ArrayList<>();
            boolean first = true;
            while (i < frames.size() && frames.get(i).numbered) {
                Frame next = frames.get(i);
                if (!first && next.index == 0) {
                    break;
                }
                group.addAll(next.bytes);
                first = false;
                i++;
            }
            payloads.add(group);
        }
        return payloads;
    }
}
