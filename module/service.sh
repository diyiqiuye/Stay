#!/system/bin/sh

MODDIR=${0%/*}
MODULE_VERSION=$(grep '^versionCode=' "$MODDIR/module.prop" 2>/dev/null | cut -f2 -d=)
[ -n "$MODULE_VERSION" ] || MODULE_VERSION=0
CONFIG=/data/adb/stay/config.xml
APP_PREFS=/data/user/0/com.stay/shared_prefs/anti_recall_config.xml

while true; do
  for user_root in /data/user/*; do
    [ -d "$user_root" ] || continue
    wx_dir="$user_root/com.tencent.mm/files"
    [ -d "$wx_dir" ] || continue
    src_apk="$MODDIR/stay.apk"
    [ -f "$src_apk" ] || continue
    module_stamp="$MODULE_VERSION-$(stat -c '%s:%Y' "$src_apk" 2>/dev/null)"
    dst_apk="$wx_dir/stay_module.apk"
    marker="$wx_dir/.stay_module.stamp"
    if [ ! -f "$dst_apk" ] || [ "$(cat "$marker" 2>/dev/null)" != "$module_stamp" ]; then
      tmp_apk="$wx_dir/.stay_module.apk.tmp"
      if cp -f "$src_apk" "$tmp_apk" 2>/dev/null; then
        wx_uid=$(stat -c '%u' "$wx_dir" 2>/dev/null)
        wx_gid=$(stat -c '%g' "$wx_dir" 2>/dev/null)
        wx_ctx=$(stat -c '%C' "$wx_dir" 2>/dev/null)
        chown "$wx_uid:$wx_gid" "$tmp_apk" 2>/dev/null
        chmod 0600 "$tmp_apk" 2>/dev/null
        [ -n "$wx_ctx" ] && chcon "$wx_ctx" "$tmp_apk" 2>/dev/null
        if mv -f "$tmp_apk" "$dst_apk" 2>/dev/null; then
          printf '%s' "$module_stamp" > "$marker" 2>/dev/null
        fi
      fi
    fi
  done
  if [ -f "$CONFIG" ] && [ -d /data/user/0/com.stay ] && [ ! -f "$APP_PREFS" ]; then
    prefs_dir=/data/user/0/com.stay/shared_prefs
    if mkdir -p "$prefs_dir" 2>/dev/null; then
      stay_uid=$(stat -c '%u' /data/user/0/com.stay 2>/dev/null)
      stay_gid=$(stat -c '%g' /data/user/0/com.stay 2>/dev/null)
      stay_ctx=$(stat -c '%C' /data/user/0/com.stay 2>/dev/null)
      seed_tmp="$prefs_dir/.anti_recall_config.xml.tmp"
      if [ -n "$stay_uid" ] && [ -n "$stay_gid" ] && cp -f "$CONFIG" "$seed_tmp" 2>/dev/null; then
        chown "$stay_uid:$stay_gid" "$prefs_dir" "$seed_tmp" 2>/dev/null
        chmod 0771 "$prefs_dir" 2>/dev/null
        chmod 0660 "$seed_tmp" 2>/dev/null
        [ -n "$stay_ctx" ] && chcon "$stay_ctx" "$prefs_dir" "$seed_tmp" 2>/dev/null
        mv -f "$seed_tmp" "$APP_PREFS" 2>/dev/null
      fi
    fi
  fi
  if [ -f "$APP_PREFS" ] && { [ ! -f "$CONFIG" ] || ! cmp -s "$APP_PREFS" "$CONFIG" 2>/dev/null; }; then
    mkdir -p /data/adb/stay 2>/dev/null
    chmod 0700 /data/adb/stay 2>/dev/null
    tmp_cfg=/data/adb/stay/.config.xml.tmp
    if cp -f "$APP_PREFS" "$tmp_cfg" 2>/dev/null; then
      chmod 0600 "$tmp_cfg" 2>/dev/null
      chown 0:0 "$tmp_cfg" 2>/dev/null
      mv -f "$tmp_cfg" "$CONFIG" 2>/dev/null
    fi
  fi
  for user_root in /data/user/*; do
    [ -d "$user_root" ] || continue
    wx_dir="$user_root/com.tencent.mm/files"
    [ -d "$wx_dir" ] || continue
    src_wp="$user_root/com.stay/files/wallpaper.img"
    [ -f "$src_wp" ] || src_wp="/data/user/0/com.stay/files/wallpaper.img"
    wp_dst="$wx_dir/stay_wallpaper.img"
    if [ -f "$src_wp" ]; then
      if [ ! -f "$wp_dst" ] || ! cmp -s "$src_wp" "$wp_dst" 2>/dev/null; then
        tmp_wp="$wx_dir/.stay_wallpaper.img.tmp"
        if cp -f "$src_wp" "$tmp_wp" 2>/dev/null; then
          wx_uid=$(stat -c '%u' "$wx_dir" 2>/dev/null)
          wx_gid=$(stat -c '%g' "$wx_dir" 2>/dev/null)
          wx_ctx=$(stat -c '%C' "$wx_dir" 2>/dev/null)
          chown "$wx_uid:$wx_gid" "$tmp_wp" 2>/dev/null
          chmod 0600 "$tmp_wp" 2>/dev/null
          [ -n "$wx_ctx" ] && chcon "$wx_ctx" "$tmp_wp" 2>/dev/null
          mv -f "$tmp_wp" "$wp_dst" 2>/dev/null
        fi
      fi
    else
      rm -f "$wp_dst" 2>/dev/null
    fi
  done
  if [ -f "$CONFIG" ]; then
    for user_root in /data/user/*; do
      [ -d "$user_root" ] || continue
      wx_dir="$user_root/com.tencent.mm/files"
      [ -d "$wx_dir" ] || continue
      dst="$wx_dir/stay_config.xml"
      if [ ! -f "$dst" ] || ! cmp -s "$CONFIG" "$dst" 2>/dev/null; then
        tmp="$wx_dir/.stay_config.xml.tmp"
        cp -f "$CONFIG" "$tmp" 2>/dev/null
        if [ -f "$tmp" ]; then
          wx_uid=$(stat -c '%u' "$wx_dir" 2>/dev/null)
          wx_gid=$(stat -c '%g' "$wx_dir" 2>/dev/null)
          wx_ctx=$(stat -c '%C' "$wx_dir" 2>/dev/null)
          chown "$wx_uid:$wx_gid" "$tmp" 2>/dev/null
          chmod 0600 "$tmp" 2>/dev/null
          [ -n "$wx_ctx" ] && chcon "$wx_ctx" "$tmp" 2>/dev/null
          mv -f "$tmp" "$dst" 2>/dev/null
        fi
      fi
    done
  fi

  for user_root in /data/user/*; do
    [ -d "$user_root" ] || continue
    wx_dir="$user_root/com.tencent.mm/files"
    stay_dir="$user_root/com.stay"
    [ -d "$wx_dir" ] || continue
    [ -d "$stay_dir/files" ] || continue
    active_src="$wx_dir/stay_active"
    active_dst="$stay_dir/files/stay_active"
    if [ -f "$active_src" ] && { [ ! -f "$active_dst" ] || ! cmp -s "$active_src" "$active_dst" 2>/dev/null; }; then
      tmp2="$stay_dir/files/.stay_active.tmp"
      cp -f "$active_src" "$tmp2" 2>/dev/null
      if [ -f "$tmp2" ]; then
        stay_uid=$(stat -c '%u' "$stay_dir/files" 2>/dev/null)
        stay_gid=$(stat -c '%g' "$stay_dir/files" 2>/dev/null)
        stay_ctx=$(stat -c '%C' "$stay_dir/files" 2>/dev/null)
        chown "$stay_uid:$stay_gid" "$tmp2" 2>/dev/null
        chmod 0600 "$tmp2" 2>/dev/null
        [ -n "$stay_ctx" ] && chcon "$stay_ctx" "$tmp2" 2>/dev/null
        mv -f "$tmp2" "$active_dst" 2>/dev/null
      fi
    fi
  done
  sleep 1
done
