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

    override fun getVersionInfo(): String = "shizuku-screencap-v1"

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
