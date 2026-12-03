package kr.drive.home;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Device-wide /proc counters; no root, process list, tracing or persistent logs. */
final class PerformanceStats {
    static final class Cpu {
        final long total, idle;
        Cpu(long total, long idle) { this.total = total; this.idle = idle; }
    }
    static Cpu cpu(String text) {
        if (text == null) return null;
        String[] fields = text.trim().split("\\s+");
        if (fields.length < 5 || !"cpu".equals(fields[0])) return null;
        long total = 0, idle = 0;
        try {
            // guest/guest_nice are already included in user/nice; only sum the first eight counters.
            for (int i = 1; i < Math.min(fields.length, 9); i++) {
                long value = Long.parseLong(fields[i]);
                if (value < 0 || total > Long.MAX_VALUE - value) return null;
                total += value;
                if (i == 4 || i == 5) idle += value;
            }
            return new Cpu(total, idle);
        } catch (NumberFormatException e) { return null; }
    }
    static double cpuPercent(Cpu before, Cpu after) {
        if (before == null || after == null || after.total <= before.total || after.idle < before.idle) return -1;
        long total = after.total - before.total, idle = after.idle - before.idle;
        return idle > total ? -1 : 100.0 * (total - idle) / total;
    }
    static double memoryPercent(String text) {
        if (text == null) return -1;
        Map<String, Long> values = new HashMap<>();
        try {
            for (String line : text.split("\n")) {
                String[] fields = line.trim().split("\\s+");
                if (fields.length >= 2) values.put(fields[0], Long.parseLong(fields[1]));
            }
            Long total = values.get("MemTotal:"), available = values.get("MemAvailable:");
            if (total == null || total <= 0) return -1;
            if (available == null) {
                // Android 4.4 kernels often lack MemAvailable. Exclude reclaimable file cache.
                Long free = values.get("MemFree:"), buffers = values.get("Buffers:"), cache = values.get("Cached:");
                if (free == null || buffers == null || cache == null) return -1;
                available = free + buffers + cache + get(values, "SReclaimable:") - get(values, "Shmem:");
            }
            if (available < 0 || available > total) return -1;
            return 100.0 * (total - available) / total;
        } catch (NumberFormatException e) { return -1; }
    }
    private static long get(Map<String, Long> values, String key) { return values.containsKey(key) ? values.get(key) : 0; }
    static String percent(double value) { return value < 0 ? "확인 중" : String.format(Locale.US, "%.0f%%", value); }
    static String read(String path, boolean firstLine) {
        try (BufferedReader in = new BufferedReader(new FileReader(path))) {
            StringBuilder text = new StringBuilder();
            for (String line; (line = in.readLine()) != null && text.length() < 16384;) {
                text.append(line).append('\n');
                if (firstLine) break;
            }
            return text.toString();
        } catch (IOException e) { return ""; }
    }
}
