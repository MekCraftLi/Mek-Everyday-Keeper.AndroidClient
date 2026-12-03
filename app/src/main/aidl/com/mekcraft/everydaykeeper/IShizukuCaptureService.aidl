package com.mekcraft.everydaykeeper;

import android.os.ParcelFileDescriptor;

interface IShizukuCaptureService {
    void destroy() = 16777114;
    int capturePngToFd(in ParcelFileDescriptor outFd) = 1;
    String getVersionInfo() = 2;
}
