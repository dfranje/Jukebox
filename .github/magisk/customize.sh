# Jukebox kao priv-app: APK + popis povlaštenih ovlasti (bez popisa se box ne bi pokrenuo).
ui_print "- Jukebox: instalacija kao sistemske (priv-app) aplikacije"
if [ ! -f "$MODPATH/system/etc/permissions/privapp-permissions-hr.thestala.jukebox.xml" ]; then
  abort "! Nedostaje popis ovlasti — modul nije ispravan"
fi
if [ ! -f "$MODPATH/system/priv-app/Jukebox/Jukebox.apk" ]; then
  abort "! Nedostaje Jukebox.apk"
fi
set_perm_recursive "$MODPATH/system" 0 0 0755 0644
ui_print "- Gotovo. Ponovno pokreni box."
