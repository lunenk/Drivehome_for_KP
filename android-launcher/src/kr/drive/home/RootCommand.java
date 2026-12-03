package kr.drive.home;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Bounded, cancellable NEMESIS client. Never kill the system service or app process. */
final class RootCommand {
    interface Clock { long now(); void pause(long ms) throws InterruptedException; }
    static final Clock CLOCK = new Clock() {
        public long now() { return System.nanoTime() / 1000000L; }
        public void pause(long ms) throws InterruptedException { Thread.sleep(ms); }
    };
    static String run(String command, long timeoutMs) {
        Process p = null;
        try {
            p = new ProcessBuilder("/system/xbin/nemesis", "root", "-c", command)
                    .redirectErrorStream(true).start();
            return collect(p, timeoutMs, CLOCK);
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); return ""; }
        catch (Exception e) { return ""; }
        finally { if (p != null) p.destroy(); }
    }
    static String collect(Process p, long timeoutMs, Clock clock) throws Exception {
        InputStream in = p.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        long start = clock.now();
        while (!Thread.currentThread().isInterrupted() && clock.now() - start < timeoutMs) {
            while (in.available() > 0) {
                int n = in.read(buf, 0, Math.min(buf.length, in.available()));
                if (n < 0) break;
                if (out.size() + n > 16384) return "";
                out.write(buf, 0, n);
            }
            try {
                int code = p.exitValue();
                // Drain bytes that raced the exit check without blocking on a live child.
                while (in.available() > 0) {
                    int n = in.read(buf, 0, Math.min(buf.length, in.available()));
                    if (n < 0) break;
                    if (out.size() + n > 16384) return "";
                    out.write(buf, 0, n);
                }
                return code == 0 ? out.toString("UTF-8") : "";
            } catch (IllegalThreadStateException running) { clock.pause(25L); }
        }
        return "";
    }
}
