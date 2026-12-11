package com.mekcraft.everydaykeeper.collector

import android.os.ParcelFileDescriptor
import com.mekcraft.everydaykeeper.IShizukuCaptureService
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell (uid 2000) process to execute screencap
 * silently into an app-owned ParcelFileDescriptor.
 */
class ShizukuCaptureUserService : IShizukuCaptureService.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun getVersionInfo(): String = "shizuku-screencap-v2-watchdog"

    override fun ensureWatchdog(packageName: String?, serviceComponent: String?, intervalSec: Int): Int {
        val pkg = packageName?.takeIf { it.matches(Regex("[a-zA-Z0-9._]+")) } ?: return -1
        val svc = serviceComponent?.takeIf { it.matches(Regex("[a-zA-Z0-9._/]+")) } ?: return -1
        val sec = intervalSec.coerceIn(15, 300)
        return try {
            val setupCmd = """
                dumpsys deviceidle whitelist +$pkg >/dev/null 2>&1 || true
                cmd appops set $pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true
                cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true
                cmd appops set $pkg SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
                am set-standby-bucket $pkg active >/dev/null 2>&1 || true
                rm -f /data/local/tmp/keeper_watchdog.stop
                if [ -f /data/local/tmp/keeper_watchdog.pid ] && grep -q "WD_VER=2" /data/local/tmp/keeper_watchdog.sh 2>/dev/null; then
                  OLD_PID=${'$'}(cat /data/local/tmp/keeper_watchdog.pid 2>/dev/null)
                  if [ -n "${'$'}OLD_PID" ] && kill -0 "${'$'}OLD_PID" 2>/dev/null; then
                    exit 0
                  fi
                fi
                if [ -f /data/local/tmp/keeper_watchdog.pid ]; then
                  OLD_PID=${'$'}(cat /data/local/tmp/keeper_watchdog.pid 2>/dev/null)
                  [ -n "${'$'}OLD_PID" ] && kill "${'$'}OLD_PID" 2>/dev/null || true
                  rm -f /data/local/tmp/keeper_watchdog.pid
                fi
                cat <<'WDEOF' > /data/local/tmp/keeper_watchdog.sh
#!/system/bin/sh
# WD_VER=2
PKG="$pkg"
SVC="$svc"
PIDFILE="/data/local/tmp/keeper_watchdog.pid"
STOPFILE="/data/local/tmp/keeper_watchdog.stop"
echo ${'$'}${'$'} > "${'$'}PIDFILE"
while [ ! -f "${'$'}STOPFILE" ]; do
  if ! pidof "${'$'}PKG" >/dev/null 2>&1 || ! dumpsys activity services "${'$'}PKG" 2>/dev/null | grep -q "isForeground=true"; then
    am broadcast --include-stopped-packages -n "${'$'}PKG/.worker.DaemonAlarmReceiver" -a com.mekcraft.everydaykeeper.ACTION_TICK_DAEMON >/dev/null 2>&1 || am start-foreground-service -n "${'$'}SVC" >/dev/null 2>&1 || true
  fi
  sleep $sec
done
rm -f "${'$'}PIDFILE"
WDEOF
                chmod 700 /data/local/tmp/keeper_watchdog.sh
                nohup /system/bin/sh /data/local/tmp/keeper_watchdog.sh >/dev/null 2>&1 </dev/null &
            """.trimIndent()
            val proc = ProcessBuilder("/system/bin/sh", "-c", setupCmd).start()
            proc.waitFor()
        } catch (_: Throwable) {
            -2
        }
    }

    override fun stopWatchdog(): Int {
        return try {
            val stopCmd = """
                touch /data/local/tmp/keeper_watchdog.stop
                if [ -f /data/local/tmp/keeper_watchdog.pid ]; then
                  OLD_PID=${'$'}(cat /data/local/tmp/keeper_watchdog.pid 2>/dev/null)
                  if [ -n "${'$'}OLD_PID" ]; then
                    kill "${'$'}OLD_PID" 2>/dev/null || true
                  fi
                  rm -f /data/local/tmp/keeper_watchdog.pid
                fi
            """.trimIndent()
            ProcessBuilder("/system/bin/sh", "-c", stopCmd).start().waitFor()
        } catch (_: Throwable) {
            -2
        }
    }

    override fun capturePngToFd(outFd: ParcelFileDescriptor?): Int {
        if (outFd == null) return -1
        return try {
            outFd.use { pfd ->
                val proc = ProcessBuilder("screencap", "-p").start()
                ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                    proc.inputStream.use { inp ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                    out.flush()
                }
                proc.waitFor()
            }
        } catch (_: Throwable) {
            -2
        }
    }
}
