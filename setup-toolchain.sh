# usage: bash setup-toolchain.sh [--force]
# 工具链放在 <repo>/build/toolchain/，被 .gitignore 忽略（约 62MB，不入库）。
# build.sh 的 TC 查找顺序是：仓库内 build/toolchain → 仓库上一级 build/toolchain → PATH。
#
# 各组件来源：
#   d8.jar, apksigner.jar   官方 build-tools r36.0.0 的 lib/ 目录（逐字节一致）
#   android.jar             SDK Platform 28 (platform-28_r06.zip)
#   zipalign.py             本仓库自带（跨架构的 Python 实现，不用官方 x86 二进制）
#   aapt2                   ⚠ 官方只稳定分发 x86-64，见下方 AAPT2 说明
set -euo pipefail

FORCE=0
for a in "$@"; do
  case "$a" in
    --force) FORCE=1 ;;
    -h|--help) sed -n '/^# usage:/,/^set -euo/p' "$0" | sed 's/^# \{0,1\}//' | grep -v '^set -euo'; exit 0 ;;
    *) echo "未知参数：$a" >&2; exit 2 ;;
  esac
done

HERE="$(cd "$(dirname "$0")" && pwd)"
TC="$HERE/build/toolchain"
BT_VER="36.0.0"
BT_ZIP_URL="https://dl.google.com/android/repository/build-tools_r36_linux.zip"
PLAT_ZIP_URL="https://dl.google.com/android/repository/platform-28_r06.zip"
PLAT_SHA1="9a4e52b1d55bd2e24216b150aafae2503d3efba6"

mkdir -p "$TC/bt35" "$TC/android-28" "$TC/.cache"

have() { [ "$FORCE" = 0 ] && [ -s "$1" ]; }

die() { echo "错误：$*" >&2; exit 1; }

need_cmd() {
  for c in "$@"; do
    command -v "$c" >/dev/null 2>&1 || die "缺少命令 $c，请先安装（如 apt install $c）"
  done
}
need_cmd curl unzip java jar python3

fetch() { # fetch <url> <dest>
  local url="$1" dest="$2"
  [ -s "$dest" ] && return 0
  echo "  ↓ $url"
  curl -fL --retry 3 --retry-delay 2 --connect-timeout 20 -o "$dest.part" "$url" \
    || die "下载失败：$url"
  mv "$dest.part" "$dest"
}

echo "工具链目录：$TC"

# ── 1. build-tools：d8.jar / apksigner.jar ──────────────────────────────────
if ! have "$TC/bt35/d8.jar" || ! have "$TC/bt35/apksigner.jar"; then
  echo "[1/3] 下载 build-tools $BT_VER（约 61MB）"
  fetch "$BT_ZIP_URL" "$TC/.cache/bt_linux.zip"
  # 包内顶层目录随版本变化（android-16/ 等），用通配符匹配
  for f in d8.jar apksigner.jar; do
    member="$(unzip -Z1 "$TC/.cache/bt_linux.zip" | grep -E "(^|/)lib/$f$" | head -1)"
    [ -n "$member" ] || die "build-tools zip 里找不到 lib/$f"
    unzip -o -q "$TC/.cache/bt_linux.zip" "$member" -d "$TC/.cache/bt_extract"
    cp "$TC/.cache/bt_extract/$member" "$TC/bt35/$f"
  done
  rm -rf "$TC/.cache/bt_extract" "$TC/.cache/bt_linux.zip"
  echo "      d8.jar / apksigner.jar 就绪"
else
  echo "[1/3] d8.jar / apksigner.jar 已存在，跳过"
fi

# ── 2. android.jar ──────────────────────────────────────────────────────────
if ! have "$TC/android-28/android.jar"; then
  echo "[2/3] 下载 SDK Platform 28（约 72MB）"
  fetch "$PLAT_ZIP_URL" "$TC/.cache/platform-28.zip"
  got="$(sha1sum "$TC/.cache/platform-28.zip" | cut -d' ' -f1)"
  [ "$got" = "$PLAT_SHA1" ] || die "platform-28 校验失败（期望 $PLAT_SHA1，实际 $got）"
  member="$(unzip -Z1 "$TC/.cache/platform-28.zip" | grep -E "(^|/)android\.jar$" | head -1)"
  [ -n "$member" ] || die "platform-28 zip 里找不到 android.jar"
  unzip -o -q "$TC/.cache/platform-28.zip" "$member" -d "$TC/.cache/plat_extract"
  cp "$TC/.cache/plat_extract/$member" "$TC/android-28/android.jar"
  rm -rf "$TC/.cache/plat_extract" "$TC/.cache/platform-28.zip"
  echo "      android.jar 就绪"
else
  echo "[2/3] android.jar 已存在，跳过"
fi

# ── 3. aapt2（按本机架构挑选，见下方说明）───────────────────────────────────
# 官方 build-tools 里的 aapt2 是 x86-64 ELF，在 aarch64 Linux（例如手机上跑的
# Linux 容器）上会 Exec format error。能跑的 aapt2 只能来自本地环境或第三方
# 构建，没有稳定公开的下载地址，所以这里按下面的顺序探测，找不到就给出提示。
if ! have "$TC/aapt2"; then
  echo "[3/3] 探测可用的 aapt2"
  found=""
  for cand in \
    "${AAPT2:-}" \
    "$(command -v aapt2 2>/dev/null || true)" \
    "/usr/local/bin/aapt2" \
    "/usr/bin/aapt2" \
    "/opt/eta/apk-analysis/current/bin/aapt2" \
    "/opt/eta/apk-analysis/current/aapt2/aapt2"
  do
    [ -n "$cand" ] || continue
    [ -x "$cand" ] || continue
    # 必须能真正执行；架构不符会在这里被筛掉
    if "$cand" version >/dev/null 2>&1; then
      found="$cand"; break
    fi
  done

  if [ -n "$found" ]; then
    case "$found" in
      */bin/aapt2)
        # 厂商包装脚本（例如 Eta 环境的 /usr/local/bin/aapt2 是 symlink，指向的
        # 又是一个硬编码绝对路径的 sh 包装）。要找到真正能执行的 ELF，否则复制
        # 过来只是把包装脚本的绝对路径再抄一遍。
        real="$(readlink -f "$found" 2>/dev/null || echo "$found")"
        probe="$real"
        # 若 real 本身还是包装脚本，从里面抽 exec 的目标
        if head -c 2 "$probe" 2>/dev/null | grep -q '#!'; then
          inner="$(sed -n 's/^[[:space:]]*exec[[:space:]]\{1,\}\([^[:space:]]*\).*/\1/p' "$probe" | head -1)"
          [ -n "$inner" ] && [ -x "$inner" ] && probe="$inner"
        fi
        cp "$probe" "$TC/aapt2"
        chmod +x "$TC/aapt2"
        # 该二进制用 $ORIGIN rpath 找 libc_musl.so，同目录的 lib64/ 必须一起带走
        if [ -d "$(dirname "$probe")/lib64" ]; then
          cp -a "$(dirname "$probe")/lib64" "$TC/"
          echo "      复制 $(dirname "$probe")/lib64 → $TC/lib64"
        fi
        echo "      复制 $probe → $TC/aapt2"
        ;;
      *)
        cp "$found" "$TC/aapt2"
        chmod +x "$TC/aapt2"
        echo "      复制 $found → $TC/aapt2"
        ;;
    esac
  else
    echo "      ⚠ 没找到能在本机执行的 aapt2。"
    echo "        x86-64 机器：从 build-tools 里取 aapt2 放进 $TC/aapt2"
    echo "        aarch64 机器：需要用本地已有的 aarch64 版，或设置 AAPT2=/path/to/aapt2"
  fi
else
  echo "[3/3] aapt2 已存在，跳过"
fi

# zipalign.py 随仓库提供（不在 build/toolchain 里，因为整个 build/ 被 gitignore），
# 这里从仓库根目录复制过去；build.sh 只从 TC 里找它。
if [ ! -s "$TC/zipalign.py" ]; then
  if [ -f "$HERE/zipalign.py" ]; then
    cp "$HERE/zipalign.py" "$TC/zipalign.py"
    chmod +x "$TC/zipalign.py"
    echo "      zipalign.py 就绪（来自仓库根目录）"
  else
    die "仓库根目录缺少 zipalign.py（应当随仓库提供）"
  fi
fi

# ── 自检 ────────────────────────────────────────────────────────────────────
echo
echo "自检："
missing=0
for f in bt35/d8.jar bt35/apksigner.jar android-28/android.jar zipalign.py; do
  if [ -s "$TC/$f" ]; then
    printf '  ✓ %s\n' "$f"
  else
    printf '  ✗ %s\n' "$f"; missing=1
  fi
done

if [ -x "$TC/aapt2" ] && "$TC/aapt2" version >/dev/null 2>&1; then
  printf '  ✓ aapt2（%s）\n' "$("$TC/aapt2" version 2>&1 | tr -d '\r' | sed '/^$/d' | head -1)"
else
  printf '  ✗ aapt2 缺失或无法执行\n'; missing=1
fi

if [ "$missing" != 0 ]; then
  echo
  echo "工具链不完整，build.sh 会报错。补齐后重跑本脚本。"
  exit 1
fi

echo
echo "工具链就绪。构建：bash watchchat/build.sh"
