#!/system/bin/sh
# VivoRoot 99491 post-gate stage script. Runs inside the cred-patched uid-0 child
# while SELinux is Permissive and hooks_defend / vr / module_notify_list are cleared.
# Only finit_module (via loadko syscall wrapper) is used to load the pre-bound LKM.
set -u

W=${0%/*}
D=${W%/*}
TOOLS="$D/tools"
WORK="$D/work"

echo "[stage] start uid=$(id -u 2>/dev/null) euid=$(id -u 2>/dev/null) ctx=$(cat /proc/self/attr/current 2>/dev/null) getenforce=$(getenforce 2>/dev/null)"

# Ensure only our own read-probe is removed (parent already removed it).
echo 0 > /sys/kernel/tracing/events/kprobes/vr_rd/enable 2>/dev/null || true
echo '-:vr_rd' >> /sys/kernel/tracing/kprobe_events 2>/dev/null || true

CAPBND=$(sed -n 's/^CapBnd:[[:space:]]*//p' /proc/self/status 2>/dev/null)
echo "[stage] CapBnd=$CAPBND"
if [ "$CAPBND" != "000001ffffffffff" ]; then
    echo "[stage] full cap_bset missing; refusing module load"
    echo 1 > /sys/fs/selinux/enforce 2>/dev/null || true
    exit 21
fi

# Make /data/adb traversable (0711) so shell-side su checks still work once Enforcing returns.
mkdir -p /data/adb 2>/dev/null || true
chmod 0711 /data/adb 2>/dev/null || true

# Place manager's ksud before finit_module so module init / sucompat can find it.
if ! cp "$WORK/ksud" /data/adb/ksud 2>/dev/null; then
    mkdir -p /data/adb 2>/dev/null || true
    cp "$WORK/ksud" /data/adb/ksud 2>/dev/null || echo "[stage] WARN: cp ksud to /data/adb/ksud failed"
fi
chmod 755 /data/adb/ksud 2>/dev/null || true
chcon u:object_r:ksu_file:s0 /data/adb/ksud 2>/dev/null || true

echo "[stage] root-side vendor gate open"
"$TOOLS/wacom99491" gate --profile "$WORK/target.conf" --work "$WORK"
gate_rc=$?
echo "[stage] gate rc=$gate_rc"
if [ "$gate_rc" -ne 0 ]; then
    echo "[stage] vendor gate open failed; restoring Enforcing"
    echo 1 > /sys/fs/selinux/enforce 2>/dev/null || true
    exit 24
fi

echo "[stage] calling finit_module via loadko"
"$TOOLS/wacom99491" loadko "$WORK/ko_bound.ko" "allow_shell=1"
load_rc=$?
echo "[stage] loadko rc=$load_rc"

i=0
while [ $i -lt 60 ]; do
    if grep -q '^kernelsu ' /proc/modules 2>/dev/null; then
        break
    fi
    sleep 0.2
    i=$((i+1))
done

if ! grep -q '^kernelsu ' /proc/modules 2>/dev/null; then
    echo "[stage] kernelsu module did not become live"
    echo 1 > /sys/fs/selinux/enforce 2>/dev/null || true
    exit 22
fi

echo "[stage] kernelsu module Live:"
grep '^kernelsu ' /proc/modules 2>/dev/null || true

# Userspace layout normalization (same convention as VivoRoot's 99490 chain).
mkdir -p /data/adb/ksu/bin /data/adb/ksu/lib /data/adb/ksu/log 2>/dev/null || true
ln -sf /data/adb/ksud /data/adb/ksu/bin/ksud 2>/dev/null || true
ln -sf /data/adb/ksud /data/adb/ksu/bin/su 2>/dev/null || true
chmod 755 /data/adb/ksud 2>/dev/null || true
chcon u:object_r:ksu_file:s0 /data/adb/ksud 2>/dev/null || true
if [ -x /data/adb/ksud ]; then
    timeout 15 /data/adb/ksud feature set shell_su_adb_only 0 >/dev/null 2>&1 || true
fi

# Restore Enforcing before reporting success.
echo 1 > /sys/fs/selinux/enforce 2>/dev/null || true
sleep 0.3
enf=$(cat /sys/fs/selinux/enforce 2>/dev/null || echo "?")
echo "[stage] after enforce restore: file=$enf getenforce=$(getenforce 2>/dev/null)"
ls -lZ /system/bin/su /data/adb/ksu/bin/su 2>/dev/null || true

if [ "$enf" = "1" ]; then
    echo "STAGE_OK"
    exit 0
fi
echo "[stage] SELinux did not return to Enforcing"
exit 23
