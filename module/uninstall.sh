#!/system/bin/sh

am force-stop com.stay 2>/dev/null

if command -v pm >/dev/null 2>&1; then
  for user in $(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9][0-9]*\):.*/\1/p'); do
    if pm path --user "$user" com.stay >/dev/null 2>&1; then
      pm uninstall --user "$user" com.stay >/dev/null 2>&1
    fi
  done
  pm uninstall com.stay >/dev/null 2>&1
fi

rm -rf /data/adb/stay
for user_root in /data/user/*; do
  [ -d "$user_root/com.tencent.mm" ] || continue
  rm -f "$user_root/com.tencent.mm/files/stay_config.xml"
  rm -f "$user_root/com.tencent.mm/files/stay_wallpaper.img"
  rm -f "$user_root/com.tencent.mm/files/stay_active"
  rm -f "$user_root/com.tencent.mm/files/stay_module.apk"
  rm -f "$user_root/com.tencent.mm/files/.stay_module.stamp"
  rm -f "$user_root/com.tencent.mm/files/antirecall_diag.txt"
  rm -f "$user_root/com.tencent.mm/shared_prefs/anti_recall.xml"
  rm -f "$user_root/com.tencent.mm/shared_prefs/anti_recall.xml.bak"
  rm -f "$user_root/com.tencent.mm/code_cache/libstay_hook.so"
done

true
