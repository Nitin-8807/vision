#!/system/bin/sh
# VISION AI Privileged System App Installer (Magisk / KernelSU)
SKIPUNZIP=0

ui_print "*****************************************"
ui_print "  VISION AI — Privileged System Brain"
ui_print "*****************************************"

# Verify APK exists in module zip under system/priv-app/VisionAI/VisionAI.apk
TARGET_DIR="$MODPATH/system/priv-app/VisionAI"
PERMS_DIR="$MODPATH/system/etc/permissions"

mkdir -p "$TARGET_DIR" "$PERMS_DIR"

if [ -f "$MODPATH/VisionAI.apk" ]; then
  mv "$MODPATH/VisionAI.apk" "$TARGET_DIR/VisionAI.apk"
fi

if [ ! -f "$TARGET_DIR/VisionAI.apk" ]; then
  ui_print "! Notice: Place app-debug.apk as system/priv-app/VisionAI/VisionAI.apk"
  ui_print "! inside this module zip before flashing."
  abort "Missing VisionAI.apk"
fi

cp -f "$MODPATH/privapp-permissions-vision.xml" "$PERMS_DIR/privapp-permissions-vision.xml"

set_perm_recursive "$MODPATH/system" 0 0 0755 0644
set_perm "$TARGET_DIR/VisionAI.apk" 0 0 0644
set_perm "$PERMS_DIR/privapp-permissions-vision.xml" 0 0 0644

ui_print "- Installed to /system/priv-app/VisionAI/"
ui_print "- Privileged permissions XML registered."
ui_print "- Reboot to activate VISION as a system brain."
