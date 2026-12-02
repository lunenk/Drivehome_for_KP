package kr.drive.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;

/**
 * Read-only Wi-Fi status for the AP icon. Dongle AP: live KP 1.8.2 observations. Stock AP (1.1.0-beta1, Claude, 2026-11-29): the built-in chip (SDIO, or HMG-API's marker) and
 * Android's own hotspot switch. The owner picks which in the launcher menu; a wrong pick only shows a hint.
 */
final class ApStatus {
    enum State {
        READY("정상", "모든 연결이 정상입니다."),
        IDLE("기기 연결 대기", "AP 서비스는 정상이지만 기기가 연결되지 않았습니다."),
        WAITING("준비 중", "Wi-Fi를 켜는 중입니다."),
        REPLUG("다시 꽂기 필요", "무선랜카드를 뽑았다가 다시 꽂아야 합니다."),
        UNRECOGNIZED("인식 안 됨", "Wi-Fi 장치를 찾지 못했습니다."),
        DRIVER("드라이버 문제", "무선랜카드 드라이버를 불러오지 못했습니다."),
        STOPPED("서비스 멈춤", "Wi-Fi 서비스가 멈췄습니다."),
        FAILED("오류", "Wi-Fi를 켜지 못했습니다."),
        UNKNOWN("확인 안 됨", "Wi-Fi 상태를 확인할 수 없습니다.");

        private final String label, description;
        State(String label, String description) {
            this.label = label;
            this.description = description;
        }
        String label() { return label; }
        String description() { return description; }
    }

    /** One live observation; fixed reason words never include device identifiers. */
    static final class Report {
        final State state;
        final String reason;
        final boolean silent;
        Report(State state, String reason, boolean silent) {
            this.state = state; this.reason = reason; this.silent = silent;
        }
    }

    private static final String BOOT_ID = "/proc/sys/kernel/random/boot_id";
    /** The built-in chip shows on SDIO once powered; HMG-API remembers one it has seen. */
    private static final String SDIO = "/sys/bus/sdio/devices", CHIP_SEEN = "/data/hmgapi/public/wifi-chip";
    /** HMG-API brings the stock projection AP up once Android's Wi-Fi service is there: give it this long after boot. */
    static final long STOCK_START_SECONDS = 180;
    private static final String SOURCE = "ap_stock";
    private static final Report NONE = new Report(State.UNKNOWN, "", false);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final Runnable changed;
    private final String probe;
    private Thread worker;
    private int generation;
    private Report report = NONE;
    private boolean started;

    ApStatus(Context context, Runnable changed) {
        this.context = context;
        this.changed = changed;
        String script = "";
        try (InputStream in = context.getAssets().open("kp-status.sh")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0;) bytes.write(buf, 0, n);
            script = bytes.toString("UTF-8");
        } catch (IOException ignored) { }
        probe = script;
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("home_ui", Context.MODE_PRIVATE);
    }

    /** Preserve an explicit choice; default to KP dongle monitoring in this variant. */
    static boolean stockSource(Context context) {
        SharedPreferences p = settings(context);
        return p.getBoolean(SOURCE, false); // KP variant defaults to the KP dongle, even if an SDIO chip exists.
    }

    static boolean saveStockSource(Context context, boolean stock) {
        return settings(context).edit().putBoolean(SOURCE, stock).commit();
    }

    /** Read again now, after the source changed. */
    void refresh() {
        if (!started) return;
        stop();
        start();
    }

    State state() { return report.state; }
    Report report() { return report; }

    void start() {
        if (started) return;
        started = true;
        publish(NONE);
        poll.run();
    }

    void stop() {
        started = false;
        generation++;
        if (worker != null) worker.interrupt();
        main.removeCallbacks(poll);
    }

    private final Runnable poll = new Runnable() {
        public void run() {
            if (!started) return;
            final int token = generation;
            if (stockSource(context)) {
                publish(stock(chipSeen(), stockApOn(), SystemClock.elapsedRealtime() / 1000L));
                main.postDelayed(this, 3000L);
                return;
            }
            worker = new Thread("drive-home-kp-status") {
                public void run() {
                    final String raw = probe.isEmpty() ? "" : RootCommand.run(probe, 4000L);
                    final Report next = readKp(raw, readBoot(), SystemClock.elapsedRealtime() / 1000L);
                    main.post(new Runnable() {
                        public void run() {
                            if (!started || token != generation) return;
                            publish(next);
                            main.postDelayed(poll, 3000L);
                        }
                    });
                }
            };
            worker.start();
        }
    };

    private void publish(Report next) { report = next; changed.run(); }

    private static String readBoot() {
        try (BufferedReader in = new BufferedReader(new FileReader(BOOT_ID))) { return in.readLine(); }
        catch (IOException e) { return ""; }
    }

    static Report readKp(String raw, String boot, long now) {
        if (raw == null || raw.length() > 16384) return NONE;
        Map<String, String> f = new HashMap<>();
        for (String line : raw.split("\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) f.put(line.substring(0, eq), line.substring(eq + 1));
        }
        if ("no".equals(f.get("installed"))) return new Report(State.UNKNOWN, "kp-missing", false);
        if (boot == null || boot.isEmpty() || !boot.equals(f.get("boot")) || !"yes".equals(f.get("complete"))) return NONE;
        try {
            long stamp = Long.parseLong(f.get("stamp"));
            if (stamp < 0 || stamp > now || now - stamp > 10) return NONE;
        } catch (Exception e) { return NONE; }
        boolean service = "yes".equals(f.get("service"));
        boolean ap = "yes".equals(f.get("ap"));
        // A current projection wins even when the dongle is off (e.g. wired CP).
        if ("yes".equals(f.get("cp")) || (service && ap && "yes".equals(f.get("aa"))))
            return new Report(State.READY, "kp-connected", false);
        if (!service) return new Report(State.STOPPED, "kp-stopped", false);
        if (!"yes".equals(f.get("enabled"))) return new Report(State.UNKNOWN, "kp-off", false);
        String dg = f.get("dongle");
        if (dg == null) return NONE;
        if ("yes".equals(f.get("recovering"))) return new Report(State.WAITING, "kp-recovering", false);
        if ("yes".equals(f.get("replug"))) return new Report(State.REPLUG,
                "yes".equals(f.get("present")) ? "kp-remove" : "kp-insert", false);
        if ("up".equals(dg) || "ok".equals(dg)) {
            if (!"yes".equals(f.get("bound"))) {
                if ("yes".equals(f.get("present"))) return new Report(State.WAITING, "kp-binding", false);
                return new Report("yes".equals(f.get("seen_before")) ? State.REPLUG : State.UNRECOGNIZED,
                        "yes".equals(f.get("seen_before")) ? "kp-insert" : "kp-absent", false);
            }
            if (ap && "yes".equals(f.get("dhcp"))) return new Report(State.IDLE, "kp-idle", false);
            return new Report(ap ? State.FAILED : State.WAITING, ap ? "kp-dhcp" : "kp-start", false);
        }
        if ("bootwait".equals(dg) || "wait".equals(dg)) return new Report(State.WAITING, "kp-start", false);
        if ("nodongle".equals(dg) || "plugto".equals(dg)) return new Report(State.UNRECOGNIZED, "kp-absent", false);
        if ("noap".equals(dg)) return new Report(State.FAILED, "kp-noap", false);
        if ("skip".equals(dg) || "chipswap".equals(dg)) return new Report(State.REPLUG, "kp-reboot", false);
        if ("blocked".equals(dg)) return new Report(State.DRIVER, "kp-blocked", false);
        if ("notlisted".equals(dg) || "notours".equals(dg)) return new Report(State.UNRECOGNIZED, "kp-unsupported", false);
        if ("nodrv".equals(dg) || "nosoc".equals(dg) || "failboot".equals(dg) || "nobind".equals(dg))
            return new Report(State.DRIVER, "kp-driver", false);
        if ("off".equals(dg)) return new Report(State.UNKNOWN, "kp-off", false);
        // Unknown/new KP states never turn green or request unsafe automatic recovery.
        return new Report(State.FAILED, "kp-check", false);
    }

    /** The built-in Wi-Fi. apOn null: Android's hotspot switch couldn't be read. */
    static Report stock(boolean chip, Boolean apOn, long nowSeconds) {
        if (apOn == null) return new Report(State.UNKNOWN, "stock-unread", false);
        if (apOn) return new Report(State.READY, "stock", false);
        boolean early = nowSeconds < STOCK_START_SECONDS;
        if (chip) return early ? new Report(State.WAITING, "stock-start", false) : new Report(State.FAILED, "stock-off", false);
        return early ? new Report(State.WAITING, "stock-find", false) : new Report(State.UNRECOGNIZED, "stock-none", false);
    }

    private static boolean chipSeen() {
        String[] devices = new File(SDIO).list();
        return (devices != null && devices.length > 0) || new File(CHIP_SEEN).exists();
    }

    /** WifiManager.isWifiApEnabled (hidden on 4.4): any failure, a missing service included, is null. */
    private Boolean stockApOn() {
        try {
            Object wifi = context.getSystemService(Context.WIFI_SERVICE);
            if (wifi == null) return null;
            return (Boolean) wifi.getClass().getMethod("isWifiApEnabled").invoke(wifi);
        } catch (Exception | LinkageError ignored) {
            return null;
        }
    }

    /** The tap's line when nothing is wrong. */
    static String ok(Report r) {
        return "모든 연결이 정상입니다.";
    }

    /** What the AP icon's tap shows: only what is not right, in plain words with what to do. Empty when all is well. */
    static List<String> problems(Report r, int carplayLinks) {
        List<String> lines = new ArrayList<>();
        if (carplayLinks > 0 || "kp-connected".equals(r.reason)) return lines;
        if (r.state == State.IDLE || r.state == State.READY) lines.add("AP 서비스는 정상이지만 기기가 연결되지 않았습니다.");
        else lines.add(reason(r));
        return lines;
    }

    private static String reason(Report r) {
        switch (r.reason) {
            case "kp-remove": return "동글을 분리해주세요.";
            case "kp-insert": return "동글을 다시 장착해주세요.";
            case "kp-absent": return "동글이 감지되지 않았습니다.";
            case "kp-start": return "동글 AP를 준비하는 중입니다. 잠시 기다려주세요.";
            case "kp-binding": return "동글을 인식하는 중입니다. 잠시 기다려주세요.";
            case "kp-recovering": return "동글을 다시 연결하는 중입니다. 잠시 기다려주세요.";
            case "kp-stopped": return "KP AP 서비스가 멈췄습니다. Korea Projection 상태를 확인해주세요.";
            case "kp-missing": return "Korea Projection이 설치되지 않았습니다.";
            case "kp-off": return "Korea Projection에서 동글 사용을 켜주세요.";
            case "kp-dhcp": return "AP의 주소 할당 서비스가 멈췄습니다. Korea Projection 상태를 확인해주세요.";
            case "kp-noap": return "동글 AP를 시작하지 못했습니다. Korea Projection 상태를 확인해주세요.";
            case "kp-reboot": return "동글 설정을 적용하려면 Korea Projection의 안내에 따라 재부팅해주세요.";
            case "kp-blocked": return "동글 보호 기능이 작동했습니다. Korea Projection 상태를 확인해주세요.";
            case "kp-unsupported": return "지원하는 동글이 아닙니다. Korea Projection 상태를 확인해주세요.";
            case "kp-driver": return "동글 드라이버를 사용할 수 없습니다. Korea Projection 상태를 확인해주세요.";
            case "kp-check": return "동글을 사용할 수 없습니다. Korea Projection 상태를 확인해주세요.";
            case "stock-start": return "내장 Wi-Fi를 켜는 중입니다. 잠시 기다려 주세요.";
            case "stock-find": return "내장 Wi-Fi를 찾는 중입니다. 잠시 기다려 주세요.";
            case "stock-off": return "내장 Wi-Fi가 꺼져 있습니다. 차량을 다시 시작해 주세요.";
            case "stock-none": return "내장 Wi-Fi가 인식되지 않았습니다.";
            case "stock-unread": return "내장 Wi-Fi 상태를 읽을 수 없습니다.";
            default: return r.state.description();
        }
    }

    /** Established TCP 7000 (wireless CarPlay) sockets in /proc/net/tcp and tcp6 lines. */
    static int carplayLinks(Iterable<String> lines) {
        int count = 0;
        for (String line : lines) {
            String[] f = line.trim().split("\\s+");
            if (f.length > 3 && f[1].endsWith(":1B58") && "01".equals(f[3])) count++;
        }
        return count;
    }

    /** -1 when neither table can be read: then the tap says nothing about CarPlay. */
    static int carplayLinks() {
        List<String> lines = new ArrayList<>();
        boolean read = false;
        for (String file : new String[]{"/proc/net/tcp", "/proc/net/tcp6"}) {
            try (BufferedReader in = new BufferedReader(new FileReader(file))) {
                for (String line; (line = in.readLine()) != null; ) lines.add(line);
                read = true;
            } catch (IOException ignored) { /* no IPv6 table on this kernel */ }
        }
        return read ? carplayLinks(lines) : -1;
    }
}
