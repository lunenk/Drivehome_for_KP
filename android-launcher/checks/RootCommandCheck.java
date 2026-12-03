package kr.drive.home;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;

public final class RootCommandCheck {
    static final class Fake extends Process {
        boolean running; int code; InputStream stream;
        Fake(boolean running, int code, String output) throws Exception { this.running = running; this.code = code; stream = new ByteArrayInputStream(output.getBytes("UTF-8")); }
        public InputStream getInputStream() { return stream; }
        public InputStream getErrorStream() { return stream; }
        public OutputStream getOutputStream() { return null; }
        public int waitFor() { return code; }
        public int exitValue() { if (running) throw new IllegalThreadStateException(); return code; }
        public void destroy() { running = false; }
    }
    static final class Clock implements RootCommand.Clock {
        long time;
        public long now() { return time; }
        public void pause(long ms) { time += ms; }
    }
    public static void main(String[] args) throws Exception {
        if (!"한글\n".equals(RootCommand.collect(new Fake(false, 0, "한글\n"), 100, new Clock()))) throw new AssertionError("UTF8 reply");
        if (!RootCommand.collect(new Fake(false, 1, "complete=yes"), 100, new Clock()).isEmpty()) throw new AssertionError("failed command");
        Clock clock = new Clock();
        if (!RootCommand.collect(new Fake(true, 0, "partial"), 100, clock).isEmpty() || clock.time != 100) throw new AssertionError("timeout");
        char[] big = new char[17000]; java.util.Arrays.fill(big, 'x');
        if (!RootCommand.collect(new Fake(false, 0, new String(big)), 100, new Clock()).isEmpty()) throw new AssertionError("bounded output");
        Thread.currentThread().interrupt();
        if (!RootCommand.collect(new Fake(true, 0, ""), 100, new Clock()).isEmpty()) throw new AssertionError("cancel");
        Thread.interrupted();
        System.out.println("5 root command checks passed");
    }
}
