package kr.drive.home;

/** 1.1.0-beta.3 (Claude, 2026-12-01): reply reading and wake detection of the safety-screen option. */
public final class StartupNoticeCheck {
    private static int cases;

    private static void expect(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        cases++;
    }

    static final class Fake implements StartupNotice.Sender {
        long time; int calls, readyAfter, cancelAfter = Integer.MAX_VALUE;
        String[] replies;
        Fake(String... replies) { this.replies = replies; }
        public long now() { return time; }
        public boolean active() { return calls < cancelAfter; }
        public boolean ready() { return time >= readyAfter; }
        public String send() { return replies[Math.min(calls++, replies.length - 1)]; }
        public void pause(long ms) { time += ms; }
    }
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("command")) { System.out.print(StartupNotice.command()); return; }
        expect(StartupNotice.outcome("Result: Parcel(00000000    '....')").equals("parcel-zero"), "parcel zero");
        expect(StartupNotice.outcome("Result: Parcel(fffffffb 00000026 00610043 006e006e '....&...C.a.n.n.')")
                .equals("boot-incomplete"), "pre-boot exception");
        expect(StartupNotice.outcome("Cannot broadcast before boot completed").equals("boot-incomplete"), "exception text");
        expect(StartupNotice.outcome("skip package\n").equals("package"), "factory82 package installed");
        expect(StartupNotice.outcome("no service\n").equals("no-service"), "no factory service");
        expect(StartupNotice.outcome("Result: Parcel(00000001 '....')").equals("unverified"), "other reply");
        expect(StartupNotice.outcome(null).equals("unverified"), "no reply");

        expect(!StartupNotice.resumed(-1, 600000), "first tick is not a resume");
        expect(!StartupNotice.resumed(1000, 1000), "awake");
        expect(!StartupNotice.resumed(1000, 1000 + StartupNotice.RESUME_GAP_MS - 1), "short sleep");
        expect(StartupNotice.resumed(1000, 1000 + StartupNotice.RESUME_GAP_MS), "QuickBoot sleep");

        // 1.1.0-beta.7: the waits are in Java (200 ms steps); the shell only leaves it to the package or calls
        String call = StartupNotice.command();
        expect(call.startsWith("[ -d " + StartupNotice.PACKAGE_DIR + " ]"), "package checked first");
        expect(call.contains("service call com.hkmc.factory 82 & sender=$!"), "only private sender is guarded");
        expect(call.indexOf("service call") == call.lastIndexOf("service call"), "one call per shell");
        expect(call.contains("sleep 3; kill \"$sender\"") && !call.contains("killall"), "deadline never kills factory or launcher");
        expect(StartupNotice.POLL_MS <= 200, "checks at least five times a second");
        Fake success = new Fake("Result: Parcel(00000000    '....')");
        expect(StartupNotice.dismiss(success).equals("parcel-zero") && success.calls == 1 && success.time == 0, "success stops immediately");
        Fake retry = new Fake("Cannot broadcast before boot completed", "no service", "", "Result: Parcel(00000000)");
        expect(StartupNotice.dismiss(retry).equals("parcel-zero") && retry.calls == 4, "retry failures until acknowledgement");
        Fake wait = new Fake("Result: Parcel(00000000)"); wait.readyAfter = 1000;
        expect(StartupNotice.dismiss(wait).equals("parcel-zero") && wait.calls == 1 && wait.time == 1000, "wait before first request");
        Fake absent = new Fake(""); absent.readyAfter = Integer.MAX_VALUE;
        expect(StartupNotice.dismiss(absent).equals("timeout") && absent.calls == 0, "missing service bounded");
        Fake broken = new Fake("");
        expect(StartupNotice.dismiss(broken).equals("timeout") && broken.calls == StartupNotice.MAX_ATTEMPTS, "failed replies bounded");
        Fake cancelled = new Fake(""); cancelled.cancelAfter = 1;
        expect(StartupNotice.dismiss(cancelled).equals("cancelled") && cancelled.calls == 1, "disable/destroy cancels sender");
        Fake existing = new Fake("skip package");
        expect(StartupNotice.dismiss(existing).equals("package") && existing.calls == 1, "delegate existing factory82 package once");
        System.out.println(cases + " safety notice cases passed");
    }
}
