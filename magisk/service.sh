#!/system/bin/sh
# Runs as root each boot (late_start service). Idempotently re-applies everything
# Circle to Search needs, so updates / server syncs can't silently undo it.
MODDIR=${0%/*}
PKG=dev.local.ctsenabler
LOG=$MODDIR/last_boot.log
# Note: output goes through a pipe, not straight to $LOG. `cmd` hands its stdout fd to
# system_server, and SELinux won't let system_server write files under /data/adb
# (every call then fails with "Failed transaction").
main() {
until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 2; done
sleep 5
echo "boot completed $(date)"

# 1. Launcher's long-press-nav-handle gate. Stop server sync from flipping it back
#    (until_reboot, so uninstalling this module restores normal sync).
device_config set_sync_disabled_for_tests until_reboot
if [ "$(device_config get launcher ENABLE_LONG_PRESS_NAV_HANDLE)" != true ]; then
  device_config put launcher ENABLE_LONG_PRESS_NAV_HANDLE true
  echo "set launcher/ENABLE_LONG_PRESS_NAV_HANDLE=true; restarting launcher"
  am force-stop com.android.launcher3
fi

# 2. Circle to Search entry-point settings.
for k in search_all_entrypoints_enabled search_press_hold_nav_handle_enabled search_long_press_home_enabled; do
  [ "$(settings get secure $k)" = 1 ] || { settings put secure $k 1; echo "set $k=1"; }
done

# 3. Make sure the Xposed module is enabled with the right scope.
CLI=""
for d in /data/adb/modules/zygisk_vector /data/adb/modules/zygisk_lsposed; do
  [ -f "$d/cli" ] && [ ! -f "$d/disable" ] && { CLI="$d/cli"; break; }
done
if [ -z "$CLI" ]; then
  echo "no Vector CLI found; enable $PKG manually (scope: System Framework + Google)"
  return 0
fi
for i in $(seq 1 30); do
  sh "$CLI" modules ls 2>/dev/null | grep -q "^$PKG " && break
  sleep 2
done
if sh "$CLI" modules ls | grep "^$PKG " | grep -q disabled; then
  sh "$CLI" modules enable "$PKG"
  echo "enabled $PKG (system_server hook loads next boot)"
fi
sh "$CLI" scope add "$PKG" system/0 com.google.android.googlequicksearchbox/0
sh "$CLI" scope ls "$PKG"
}

main </dev/null 2>&1 | cat >"$LOG"
