package com.munumaJlu3m.linux3hp.x11;

import android.os.ParcelFileDescriptor;
import android.view.Surface;

interface IX11CmdEntry {
    ParcelFileDescriptor getXConnection();
    ParcelFileDescriptor getLogcatOutput();
    void reportFatalError(String message);
    void windowChanged(in Surface surface);
    void cursorWindowChanged(in Surface surface);
    boolean isProbing();
    void probeDrawn(int pixel);
}
