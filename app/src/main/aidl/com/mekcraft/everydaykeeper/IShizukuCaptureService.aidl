package com.mekcraft.everydaykeeper;

import android.os.ParcelFileDescriptor;

interface IShizukuCaptureService {
    void destroy() = 16777114;
    int capturePngToFd(in ParcelFileDescriptor outFd) = 1;
    String getVersionInfo() = 2;
    int ensureWatchdog(String packageName, String serviceComponent, int intervalSec) = 3;
    int stopWatchdog() = 4;
    String getBluetoothDiagnostics() = 5;
    int copyBtsnoopToFd(in ParcelFileDescriptor outFd) = 6;
}
