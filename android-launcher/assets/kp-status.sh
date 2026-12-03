#!/system/bin/sh
# Codex: read-only adapter for StopDragon/korea-projection v1.8.2 (8ac5bee).
# Never source KP scripts: their initialization can change permissions/settings.
# Override roots only in host fixtures; the APK supplies no overrides.
KP_APP=${KP_APP:-/data/nemesis/apps/korea.projection}
KP_WORK=${KP_WORK:-/data/local/tmp/korea.projection}
KP_BACKUP=${KP_BACKUP:-/data/nemesis/backup/korea.projection}
KP_PROC=${KP_PROC:-/proc}
KP_USB=${KP_USB:-/sys/bus/usb/devices}
KP_HINT=${KP_HINT:-/data/local/tmp/korea-projection-hint.txt}
KP_BB=${KP_BB:-$KP_APP/bin/busybox}
exec 2>/dev/null
[ -d "$KP_APP" ] || { echo 'installed=no'; exit 0; }
[ -x "$KP_BB" ] || exit 1
boot=; read -r boot < "$KP_PROC/sys/kernel/random/boot_id"
[ -n "$boot" ] || exit 1
stamp=; read -r stamp rest < "$KP_PROC/uptime"
echo 'installed=yes'
echo "boot=$boot"
echo "stamp=${stamp%%.*}"
# One process snapshot. Match executable + argument positions, never arbitrary
# command substrings (the NEMESIS -c command contains this entire script).
"$KP_BB" ps -o pid,stat,args | "$KP_BB" awk -v svc="$KP_APP/svc/hotspot.sh" '
  $2 !~ /Z/ {
    if (($3 == "sh" || $3 == "/system/bin/sh") && $4 == svc) s=1;
    if (($3 == "hostapd" || $3 == "/system/bin/hostapd") && $4 == "/data/misc/wifi/hostapd-kp.conf") a=1;
  }
  END { print "service=" (s ? "yes" : "no"); print "ap=" (a ? "yes" : "no") }'
pid=; db=; read -r pid db < "$KP_WORK/dnsmasq.pid"
dhcp=no
case "$pid" in ''|*[!0-9]*) ;; *)
  if [ "$db" = "$boot" ]; then
    comm=; state=; read -r ignored comm state rest < "$KP_PROC/$pid/stat"
    [ "$comm" = '(dnsmasq)' ] && [ "$state" != Z ] && [ -n "$state" ] && dhcp=yes
  fi ;;
esac
echo "dhcp=$dhcp"
on=no; [ -f "$KP_BACKUP/dongle.on" ] && on=yes
echo "enabled=$on"
svcboot=; read -r svcboot rest < "$KP_WORK/svc.start"
# Private dongle.state has no boot ID: trust it only after svc.start matches.
if [ "$svcboot" = "$boot" ]; then
  dg=; read -r dg rest < "$KP_WORK/dongle.state"
  echo "dongle=$dg"
  for flag in dongle.seen1 dg.plugagain dg.ladder; do
    fb=; phase=; read -r fb phase rest < "$KP_WORK/$flag"
    if [ "$fb" = "$boot" ]; then
      case "$flag" in
        dongle.seen1) echo 'seen_before=yes' ;;
        dg.plugagain) echo 'replug=yes' ;;
        dg.ladder) [ "$phase" = run ] && echo 'recovering=yes' ;;
      esac
    fi
  done
else
  echo 'dongle=bootwait'
fi
bound=no
for iface in "$KP_USB"/*:*; do
  [ -d "$iface" ] || continue
  drv=$("$KP_BB" readlink "$iface/driver")
  case "$drv" in *rtl88x2bu|*rtl8851bu) bound=yes ;; esac
done
echo "bound=$bound"
# Presence is needed only for KP's explicit unplug/replug request. The four
# VID:PID hashes are KP 1.8.2's public DG_USB_OK values, not a driver allowlist.
# Do not log IDs, product strings, MACs, SSIDs or passwords.
if [ "$bound" = no ]; then
  present=no
  for dev in "$KP_USB"/*; do
    vid=; product=; read -r vid < "$dev/idVendor"; read -r product < "$dev/idProduct"
    [ -n "$vid" ] && [ -n "$product" ] || continue
    hash=$(echo "kp180|$vid:$product" | "$KP_BB" sha1sum); hash=${hash%% *}
    case "$hash" in
      a058e11a8b4cb4836e19ff30334e96c8f9f595a5|d9ba2add44d51eb5bde27ff962df62c33c61b3fc|420fcb2c4a82e7c4bb5c197851e936cbf827e96a|6191a2bcab4c54cd3aa6a4e6b432b76d36113309) present=yes; break ;;
    esac
  done
else present=yes; fi
echo "present=$present"
# AA readiness (aa_ready/sys.kp.aa_ap) is NOT an active AA session.
hb=; aa=
while IFS= read -r line; do
  case "$line" in boot=*) hb=${line#boot=} ;; aa=*) aa=${line#aa=} ;; esac
done < "$KP_HINT"
[ "$hb" = "$boot" ] && [ "$aa" = ok ] && echo 'aa=yes'
# TCP 7000 ESTABLISHED, matching the original launcher. Includes wired CP;
# a listener or Bluetooth pairing alone does not count as projection.
for table in tcp tcp6; do
  [ -r "$KP_PROC/net/$table" ] || continue
  "$KP_BB" awk '$4 == "01" && $2 ~ /:1B58$/ { found=1 } END { if (found) print "cp=yes" }' "$KP_PROC/net/$table"
done
echo 'complete=yes'
