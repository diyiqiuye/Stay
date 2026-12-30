#!/system/bin/sh

SKIPUNZIP=1

ui_print " "
ui_print "       WeChat, Beyond the Ordinary"
ui_print " "

[ "$ARCH" = "arm64" ] || abort "! 仅支持 arm64 设备"
unzip -t "$ZIPFILE" >/dev/null 2>&1 || abort "! 安装包已损坏"

ENTRIES="$MODPATH/.stay_entries"
unzip -l "$ZIPFILE" > "$ENTRIES" || abort "! 无法读取安装包"

has_entry() {
  awk -v e="$1" '$NF == e { found=1 } END { exit !found }' "$ENTRIES"
}

extract_file() {
  mkdir -p "$(dirname "$2")" 2>/dev/null
  unzip -p "$ZIPFILE" "$1" > "$2" || abort "! 无法提取 $1"
}

for entry in module.prop service.sh action.sh uninstall.sh \
  assets/stay_module/classes.dex assets/stay_module/zygisk/arm64-v8a.so \
  lib/arm64-v8a/libstay_hook.so lib/arm64-v8a/libdexkit.so \
  lib/arm64-v8a/libglasmio_liquid_menu_sdf.so lib/arm64-v8a/libandroidx.graphics.path.so \
  stay.apk
do
  has_entry "$entry" || abort "! 安装包缺少 $entry"
done

ui_print "- 正在检查 Zygisk 环境"
ZYGISK_NAME=""
for folder in /data/adb/modules/* /data/adb/modules_update/*
do
  [ -d "$folder" ] || continue
  ([ -f "$folder/disable" ] || [ -f "$folder/remove" ]) && continue
  [ -z "$(find "$folder" -type f -name 'zygiskd*' -print -quit 2>/dev/null)" ] && continue
  name=$(grep '^name=' "$folder/module.prop" 2>/dev/null | cut -f2 -d=)
  [ -z "$name" ] && name="Zygisk"
  ZYGISK_NAME=$name
done
if [ -n "$ZYGISK_NAME" ]; then
  ui_print "- 检测到 Zygisk 环境：$ZYGISK_NAME"
else
  ui_print "! 未检测到 Zygisk，请先安装 Zygisk Next 或 ReZygisk"
fi

ui_print "- 正在部署模块文件"
extract_file module.prop "$MODPATH/module.prop"
extract_file service.sh "$MODPATH/service.sh"
extract_file action.sh "$MODPATH/action.sh"
extract_file uninstall.sh "$MODPATH/uninstall.sh"
mkdir -p "$MODPATH/packages/com.tencent.mm" "$MODPATH/zygisk" "$MODPATH/lib/arm64-v8a"

for dex in classes.dex classes2.dex classes3.dex classes4.dex classes5.dex
do
  if has_entry "assets/stay_module/$dex"; then
    extract_file "assets/stay_module/$dex" "$MODPATH/$dex"
  fi
done
extract_file assets/stay_module/zygisk/arm64-v8a.so "$MODPATH/zygisk/arm64-v8a.so"
extract_file lib/arm64-v8a/libstay_hook.so "$MODPATH/lib/arm64-v8a/libstay_hook.so"
extract_file lib/arm64-v8a/libdexkit.so "$MODPATH/lib/arm64-v8a/libdexkit.so"
extract_file lib/arm64-v8a/libglasmio_liquid_menu_sdf.so "$MODPATH/lib/arm64-v8a/libglasmio_liquid_menu_sdf.so"
extract_file lib/arm64-v8a/libandroidx.graphics.path.so "$MODPATH/lib/arm64-v8a/libandroidx.graphics.path.so"

mkdir -p /data/adb/stay 2>/dev/null
chmod 0700 /data/adb/stay 2>/dev/null
if [ -f /data/adb/stay/config.xml ]; then
  ui_print "- 保留已有模块配置"
else
  ui_print "- 模块配置目录已就绪"
fi

extract_file stay.apk "$MODPATH/stay.apk" || abort "! 无法提取 Stay 应用安装包"
chmod 0644 "$MODPATH/stay.apk" 2>/dev/null

seed_stay_prefs() {
  user=$1
  stay_dir="/data/user/$user/com.stay"
  [ -d "$stay_dir" ] || return 0
  [ -f /data/adb/stay/config.xml ] || return 0
  prefs_dir="$stay_dir/shared_prefs"
  prefs_file="$prefs_dir/anti_recall_config.xml"
  [ -f "$prefs_file" ] && return 0
  uid=$(stat -c '%u' "$stay_dir" 2>/dev/null)
  gid=$(stat -c '%g' "$stay_dir" 2>/dev/null)
  ctx=$(stat -c '%C' "$stay_dir" 2>/dev/null)
  [ -n "$uid" ] && [ -n "$gid" ] || return 0
  mkdir -p "$prefs_dir" 2>/dev/null || return 0
  tmp="$prefs_dir/.anti_recall_config.xml.tmp"
  cp -f /data/adb/stay/config.xml "$tmp" 2>/dev/null || return 0
  chown "$uid:$gid" "$prefs_dir" "$tmp" 2>/dev/null
  chmod 0771 "$prefs_dir" 2>/dev/null
  chmod 0660 "$tmp" 2>/dev/null
  [ -n "$ctx" ] && chcon "$ctx" "$prefs_dir" "$tmp" 2>/dev/null
  mv -f "$tmp" "$prefs_file" 2>/dev/null
}

install_stay_pkg() {
  out=$(pm install -r --user "$1" "$MODPATH/stay.apk" 2>&1)
  code=$?
  [ -n "$out" ] && ui_print "  $out"
  [ "$code" -ne 0 ] && ui_print "! 无法为用户 $1 安装 Stay 应用"
  return "$code"
}

if command -v pm >/dev/null 2>&1; then
  installed=0
  if [ -n "$(pm list packages --user -1 com.stay 2>/dev/null)" ]; then
    for user in $(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9][0-9]*\):.*/\1/p'); do
      if [ "$user" != "999" ] && pm path --user "$user" com.stay >/dev/null 2>&1; then
        installed=1
        ui_print "- 正在更新用户 $user 的 Stay 应用"
        install_stay_pkg "$user" || true
        seed_stay_prefs "$user"
      fi
    done
  fi
  if [ "$installed" = "0" ]; then
    ui_print "- 正在为用户 0 安装 Stay 应用"
    install_stay_pkg 0 || true
    seed_stay_prefs 0
  fi
else
  ui_print "! 当前环境无法调用 pm，跳过 Stay 应用安装"
fi

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
rm -f "$ENTRIES"
ui_print "- 安装完成，重启后生效"
