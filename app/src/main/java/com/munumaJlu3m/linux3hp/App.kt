package com.munumaJlu3m.linux3hp

import android.app.Application
import com.munumaJlu3m.linux3hp.core.ArchiveExtractor
import com.munumaJlu3m.linux3hp.core.AudioServer
import com.munumaJlu3m.linux3hp.core.DiagnosticsDoctor
import com.munumaJlu3m.linux3hp.core.GpuDriverManager
import com.munumaJlu3m.linux3hp.core.MirrorResolver
import com.munumaJlu3m.linux3hp.core.PowerThermalManager
import com.munumaJlu3m.linux3hp.core.ProcessPortManager
import com.munumaJlu3m.linux3hp.core.ResourceMonitor
import com.munumaJlu3m.linux3hp.core.RootfsInstaller
import com.munumaJlu3m.linux3hp.core.RuntimeEngine
import com.munumaJlu3m.linux3hp.core.SessionCoordinator
import com.munumaJlu3m.linux3hp.core.SettingsStore
import com.munumaJlu3m.linux3hp.core.SnapshotManager
import com.munumaJlu3m.linux3hp.core.StorageManager
import com.munumaJlu3m.linux3hp.core.UsbPassthroughManager

class App : Application() {
    lateinit var coordinator: SessionCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        val settingsStore = SettingsStore(this)
        val runtimeEngine = RuntimeEngine(this)
        val extractor = ArchiveExtractor(this)
        val mirrorResolver = MirrorResolver()
        val storageManager = StorageManager(this)
        val snapshotManager = SnapshotManager(this, settingsStore, runtimeEngine)
        val audioServer = AudioServer()
        val resourceMonitor = ResourceMonitor(this)
        val gpuDriverManager = GpuDriverManager(this)
        val usbPassthroughManager = UsbPassthroughManager(this)
        val powerThermalManager = PowerThermalManager(this)
        val processPortManager = ProcessPortManager()
        val diagnosticsDoctor = DiagnosticsDoctor(this, runtimeEngine)
        val installer = RootfsInstaller(
            context = this,
            runtimeEngine = runtimeEngine,
            mirrorResolver = mirrorResolver,
            extractor = extractor
        )
        coordinator = SessionCoordinator(
            context = this,
            settingsStore = settingsStore,
            runtimeEngine = runtimeEngine,
            installer = installer,
            storageManager = storageManager,
            snapshotManager = snapshotManager,
            audioServer = audioServer,
            resourceMonitor = resourceMonitor,
            gpuDriverManager = gpuDriverManager,
            usbPassthroughManager = usbPassthroughManager,
            powerThermalManager = powerThermalManager,
            processPortManager = processPortManager,
            diagnosticsDoctor = diagnosticsDoctor
        )
    }
}
