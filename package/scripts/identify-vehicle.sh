#!/system/bin/sh
# NEMESIS 1.17: preinstall runs in staging; the existing DB row survives until postinstall.
set -eu
umask 022
db=/data/nemesis/packages.db
[ ! -f vehicle ] || exit 0
selection='|'
existing=0
if [ -r "$db" ]; then
    while IFS='|' read -r id rest; do
        if [ "$id" = kr.drive.home ]; then existing=1; break; fi
    done < "$db"
elif [ -e "$db" ]; then
    existing=1
fi
if [ "$existing" = 0 ]; then
    firmware=$(getprop ro.build.product 2>/dev/null) || firmware=''
    case "$firmware" in
        *.KOR.0000.V*|*.KOR.S5W_M.V*)
            product=${firmware%%.*}
            while IFS='|' read -r code model default; do
                if [ "$code" = "$product" ]; then selection="$model|$default"; break; fi
            done < vehicle-map.txt
            ;;
    esac
fi
# Catalog IDs contain no echo options or escape sequences; stock mksh has no printf.
echo "$selection" > vehicle.tmp
mv vehicle.tmp vehicle
