package kr.drive.home;

import java.util.Arrays;
import java.util.Collections;

public final class ApStatusCheck {
    private static int checks;
    private static final String BASE = "installed=yes\nboot=current\nstamp=100\ncomplete=yes\nservice=yes\nenabled=yes\ndongle=ok\nbound=yes\nap=yes\ndhcp=yes\n";
    private static void check(ApStatus.State state, String extra, String message) {
        ApStatus.Report r = ApStatus.readKp(BASE + extra, "current", 103);
        if (r.state != state) throw new AssertionError(extra + ": " + r.state);
        if (message != null && !ApStatus.problems(r, 0).equals(Arrays.asList(message)))
            throw new AssertionError(extra + ": " + ApStatus.problems(r, 0));
        checks++;
    }
    public static void main(String[] args) {
        check(ApStatus.State.IDLE, "", "AP 서비스는 정상이지만 기기가 연결되지 않았습니다.");
        check(ApStatus.State.READY, "cp=yes\n", null);
        check(ApStatus.State.READY, "aa=yes\n", null);
        check(ApStatus.State.IDLE, "aa_ready=1\n", null); // ready is not connected
        check(ApStatus.State.STOPPED, "service=no\naa=yes\n", null); // stale AA after service death
        check(ApStatus.State.WAITING, "ap=no\naa=yes\n", null);
        check(ApStatus.State.FAILED, "dhcp=no\n", null);
        check(ApStatus.State.UNRECOGNIZED, "bound=no\npresent=no\n", "동글이 감지되지 않았습니다.");
        check(ApStatus.State.REPLUG, "bound=no\npresent=no\nseen_before=yes\n", "동글을 다시 장착해주세요.");
        check(ApStatus.State.REPLUG, "replug=yes\npresent=yes\n", "동글을 분리해주세요.");
        check(ApStatus.State.REPLUG, "replug=yes\npresent=no\n", "동글을 다시 장착해주세요.");
        check(ApStatus.State.WAITING, "recovering=yes\nreplug=yes\n", null);
        check(ApStatus.State.WAITING, "dongle=bootwait\n", null);
        check(ApStatus.State.WAITING, "dongle=wait\n", null);
        check(ApStatus.State.REPLUG, "dongle=skip\n", null);
        check(ApStatus.State.REPLUG, "dongle=chipswap\n", null);
        check(ApStatus.State.DRIVER, "dongle=blocked\n", null);
        check(ApStatus.State.UNRECOGNIZED, "dongle=notlisted\n", null);
        check(ApStatus.State.FAILED, "dongle=noap\n", null);
        check(ApStatus.State.FAILED, "dongle=newfuturestate\n", null);
        check(ApStatus.State.UNKNOWN, "enabled=no\n", null);
        check(ApStatus.State.UNKNOWN, "boot=previous\n", null);
        check(ApStatus.State.UNKNOWN, "stamp=104\n", null);
        check(ApStatus.State.UNKNOWN, "stamp=1\n", null);
        check(ApStatus.State.UNKNOWN, "stamp=-1\n", null);
        check(ApStatus.State.UNKNOWN, "complete=no\n", null);
        for (String bad : new String[]{null, "", "100 ready ok", "boot=current\nstamp=100\n"}) {
            if (ApStatus.readKp(bad, "current", 100).state != ApStatus.State.UNKNOWN) throw new AssertionError("invalid snapshot");
            checks++;
        }
        if (!ApStatus.problems(ApStatus.readKp(BASE + "aa=yes\n", "current", 103), 0).isEmpty()) throw new AssertionError("AA connected");
        if (!ApStatus.problems(ApStatus.readKp(BASE + "enabled=no\n", "current", 103), 1).isEmpty()) throw new AssertionError("wired projection");
        if (!ApStatus.ok(ApStatus.readKp(BASE, "current", 103)).equals("모든 연결이 정상입니다.")) throw new AssertionError("normal message");
        if (ApStatus.stock(true, true, 200).state != ApStatus.State.READY) throw new AssertionError("stock on");
        if (ApStatus.stock(true, false, 200).state != ApStatus.State.FAILED) throw new AssertionError("stock off");
        if (ApStatus.stock(true, null, 200).state != ApStatus.State.UNKNOWN) throw new AssertionError("stock unreadable");
        if (ApStatus.carplayLinks(Collections.singletonList("0: 0100A8C0:1B58 0200A8C0:C351 0A 0")) != 0) throw new AssertionError("listener");
        System.out.println((checks + 7) + " KP AP checks passed");
    }
}
