#!/system/bin/sh

CONFIG=/data/adb/stay/config.xml
APP_PREFS=/data/user/0/com.stay/shared_prefs/anti_recall_config.xml

while true; do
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
