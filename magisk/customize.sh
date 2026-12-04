# Installed by Magisk (as root, in the running system).
PKG=dev.local.ctsenabler

if [ ! -d /data/adb/modules/zygisk_vector ] && [ ! -d /data/adb/modules/zygisk_lsposed ]; then
  ui_print "! Vector/LSPosed not found: the Xposed hooks won't load until you install it."
fi
if [ "$(magisk --sqlite "SELECT value FROM settings WHERE key='zygisk'" 2>/dev/null)" != "value=1" ]; then
  ui_print "! Zygisk is off: enable it in Magisk settings."
fi

# The hook APK ships as a system app (system/app/CtsEnabler). Remove any
# user-installed copy so it doesn't shadow the system one.
if pm path "$PKG" 2>/dev/null | grep -q '/data/app/'; then
  ui_print "- Removing user-installed copy of $PKG (now provided as a system app)"
  pm uninstall "$PKG" >/dev/null 2>&1
fi

ui_print "- Reboot, then reboot once more on first install"
ui_print "  (first boot enables the Vector module; second boot loads its system_server hook)"
