#!/system/bin/sh
# On upgrade NEMESIS has already extracted the incoming package before calling this hook.
set -eu
stage=/data/local/tmp/nemesis/stage/kr.drive.home
if [ -f vehicle ] && [ -f "$stage/scripts/identify-vehicle.sh" ]; then
    # pm uninstall clears Android preferences before the incoming preinstall hook.
    prefs=/data/data/kr.drive.home/shared_prefs/home_ui.xml
    saved=
    if [ -r "$prefs" ]; then
        while IFS= read -r line; do
            case "$line" in
                *'<string name="wallpaper">'*'</string>'*)
                    value=${line#*'<string name="wallpaper">'}
                    value=${value%%'</string>'*}
                    case "$value" in ''|*[!a-z0-9_-]*) ;; *) saved=$value ;; esac
                    break
                    ;;
            esac
        done < "$prefs"
    fi
    if [ -n "$saved" ]; then
        IFS= read -r seed < vehicle
        printf '%s\n%s\n' "$seed" "$saved" > "$stage/vehicle"
    else
        cp vehicle "$stage/vehicle"
    fi
    chmod 0644 "$stage/vehicle"
fi
