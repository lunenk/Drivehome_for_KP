package kr.drive.home;

public final class PerformanceStatsCheck {
    private static int checks;
    private static void equal(double expected, double actual) {
        if (Math.abs(expected - actual) > 0.001) throw new AssertionError(expected + " != " + actual);
        checks++;
    }
    public static void main(String[] args) {
        PerformanceStats.Cpu a = PerformanceStats.cpu("cpu 100 0 50 850 0 0 0 0 10 0");
        PerformanceStats.Cpu b = PerformanceStats.cpu("cpu 120 0 60 920 0 0 0 0 30 0");
        equal(30, PerformanceStats.cpuPercent(a, b)); // guest must not be counted twice
        equal(-1, PerformanceStats.cpuPercent(null, b));
        equal(-1, PerformanceStats.cpuPercent(a, a));
        equal(-1, PerformanceStats.cpuPercent(b, a)); // reboot/counter reset
        equal(0, PerformanceStats.cpuPercent(a, PerformanceStats.cpu("cpu 100 0 50 900 50 0 0 0")));
        equal(-1, PerformanceStats.cpuPercent(a, PerformanceStats.cpu("cpu broken")));
        equal(-1, PerformanceStats.cpuPercent(a, PerformanceStats.cpu("cpu 1 2 3 -4")));
        equal(60, PerformanceStats.memoryPercent("MemTotal: 1000 kB\nMemAvailable: 400 kB\n"));
        equal(65, PerformanceStats.memoryPercent("MemTotal: 1000 kB\nMemFree: 100 kB\nBuffers: 50 kB\nCached: 200 kB\nSReclaimable: 50 kB\nShmem: 50 kB\n"));
        equal(-1, PerformanceStats.memoryPercent(""));
        equal(-1, PerformanceStats.memoryPercent("MemTotal: 1000 kB\nMemAvailable: 2000 kB"));
        equal(-1, PerformanceStats.memoryPercent("MemTotal: 1000 kB\nMemFree: 200 kB"));
        equal(-1, PerformanceStats.memoryPercent("MemTotal: 0 kB\nMemAvailable: 0 kB"));
        System.out.println(checks + " CPU/memory checks passed");
    }
}
