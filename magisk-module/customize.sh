#!/system/bin/sh
ui_print "- Installing VISION AI as Privileged System App..."
mkdir -p "$MODPATH/system/priv-app/VisionAI"
mkdir -p "$MODPATH/system/etc/permissions"
cp "$MODPATH/privapp-permissions-vision.xml" "$MODPATH/system/etc/permissions/privapp-permissions-vision.xml"
set_perm_recursive "$MODPATH/system" 0 0 0755 0644
