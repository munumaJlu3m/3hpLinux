package com.munumaJlu3m.linux3hp.core

object PtyBridge {
    init {
        System.loadLibrary("ptybridge")
    }

    external fun createSubprocess(
        cmd: String,
        cwd: String,
        args: Array<String>,
        env: Array<String>,
        rows: Int,
        cols: Int
    ): IntArray?

    external fun setPtyWindowSize(fd: Int, rows: Int, cols: Int)

    external fun waitForProcess(pid: Int): Int

    external fun signalProcessGroup(pid: Int, signal: Int)

    external fun closeFd(fd: Int)

    external fun chmodPath(path: String, mode: Int): Int

    external fun symlinkPath(target: String, linkPath: String): Int

    external fun setProcessNice(pid: Int, niceValue: Int): Int
}
