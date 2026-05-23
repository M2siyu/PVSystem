#!/usr/bin/env bash
# 纯内网 ARM64 服务器：从 offline-images/ 加载 4 个 tar（无需 Maven、npm、外网、毕昇基础 tar）
# 毕昇 JDK 已打入 pvsystem/backend:offline，内网包不含 pvsystem/bisheng-jdk11:11。
#
# 用法（内网 ARM 仓库根目录；勿在本机 x86 开发机执行，会覆盖 redis/zlm 为 arm64）:
#   chmod +x scripts/load-arm64-offline.sh
#   ./scripts/load-arm64-offline.sh
#   export PV_LAN_HOST=192.168.x.x
#   docker compose up -d --no-build --pull never

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/offline-images"
MANIFEST="$OUT/manifest.json"

if [[ ! -f "$MANIFEST" ]]; then
  echo "缺少 $MANIFEST" >&2
  echo "请在有网 Windows 上执行: .\\scripts\\export-arm64-offline.ps1" >&2
  exit 1
fi

HOST_ARCH="$(uname -m 2>/dev/null || true)"
PLATFORM="$(python3 -c "import json; print(json.load(open('$MANIFEST', encoding='utf-8-sig')).get('platform',''))" 2>/dev/null || true)"

if [[ -n "$PLATFORM" ]]; then
  echo "离线包平台: $PLATFORM（4 个 tar，不含毕昇基础镜像）"
  EXPECT="${PLATFORM#linux/}"
  if [[ "$EXPECT" == "arm64" && -n "$HOST_ARCH" && "$HOST_ARCH" != "aarch64" && "$HOST_ARCH" != "arm64" ]]; then
    echo "警告: 离线包为 ARM64，当前主机架构为 $HOST_ARCH，镜像可能无法运行。" >&2
  fi
fi

python3 - "$MANIFEST" "$OUT" <<'PY'
import json, subprocess, sys, tarfile
from pathlib import Path

manifest_path, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
data = json.loads(manifest_path.read_text(encoding="utf-8-sig"))
expect = (data.get("platform") or "").replace("linux/", "") or None

INTRANET_TARS = frozenset({
    "redis-7-alpine.tar",
    "zlmediakit-master.tar",
    "pvsystem-backend-offline.tar",
    "pvsystem-frontend-offline.tar",
})
BISHENG_TAR = "pvsystem-bisheng-jdk11-11.tar"

images = data.get("images") or []
files = {e.get("file") for e in images if e.get("file")}
if BISHENG_TAR in files:
    raise SystemExit(
        f"manifest 仍包含 {BISHENG_TAR}；请用新版 export-arm64-offline.ps1 重新导出（内网包固定 4 个 tar）。"
    )
if files != INTRANET_TARS:
    extra = sorted(files - INTRANET_TARS)
    missing = sorted(INTRANET_TARS - files)
    msg = ["离线包 manifest 与要求的 4 个 tar 不一致。"]
    if missing:
        msg.append("缺少: " + ", ".join(missing))
    if extra:
        msg.append("多余: " + ", ".join(extra))
    raise SystemExit(" ".join(msg))

count = data.get("packageTarCount")
if count is not None and int(count) != 4:
    raise SystemExit(f"packageTarCount={count}，期望 4。")

def tar_arch(path: Path):
    with tarfile.open(path) as tf:
        m = json.load(tf.extractfile("manifest.json"))
        cfg = json.load(tf.extractfile(m[0]["Config"]))
        return cfg.get("architecture")

for entry in images:
    tar = out_dir / entry["file"]
    if not tar.is_file():
        raise SystemExit(f"缺少归档: {tar}")
    if expect:
        arch = tar_arch(tar)
        if arch and arch != expect:
            raise SystemExit(f"{entry['file']} 架构={arch}，与包要求 {expect} 不一致")
    print(f"==> docker load {entry['file']} ({entry['image']})")
    subprocess.run(["docker", "load", "-i", str(tar)], check=True)

print("镜像加载完成（4 个 tar）。")
PY

echo ""
echo "启动（勿使用 --build，勿省略 --pull never）："
echo "  export PV_LAN_HOST=192.168.x.x"
echo "  docker compose up -d --no-build --pull never"
echo ""
echo "访问: 前端 http://<宿主机IP>  后端 http://<宿主机IP>:8080  ZLM http://<宿主机IP>:18080"
