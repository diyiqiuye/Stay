#!/system/bin/sh

MODDIR="${0%/*}"
PKG=com.stay
ACTIVITY=com.stay.ui.MainActivity
APK_FILE="$MODDIR/stay.apk"

install_pkg() {
  out=$(pm install -r --user "$1" "$APK_FILE" 2>&1)
  code=$?
  [ -n "$out" ] && echo "$out"
  [ "$code" -ne 0 ] && echo "! 无法为用户 $1 安装 Stay 应用"
  return "$code"
}

launch_pkg() {
  echo "- 正在用户 $1 上打开 Stay"
  am start -n "$PKG/$ACTIVITY" --user "$1"
}

if command -v pm >/dev/null 2>&1; then
  for user in $(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9][0-9]*\):.*/\1/p'); do
    if [ "$user" != "999" ] && pm path --user "$user" "$PKG" >/dev/null 2>&1; then
      launch_pkg "$user"
      exit 0
    fi
  done
  echo "- 未找到 Stay 应用，正在为用户 0 安装"
  if install_pkg 0; then
    launch_pkg 0
  fi
else
  echo "! 当前环境无法调用 pm"
fi
