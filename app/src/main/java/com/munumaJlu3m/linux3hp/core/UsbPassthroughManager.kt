package com.munumaJlu3m.linux3hp.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class UsbPassthroughManager(private val context: Context) {

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private val bridgeRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var usbConn: UsbDeviceConnection? = null
    private var usbIface: UsbInterface? = null
    private var bridgeThread: Thread? = null
    @Volatile
    private var activeClient: Socket? = null

    @Volatile
    var serialBridgePort: Int = 0
        private set

    @Volatile
    var bridgedDeviceName: String? = null
        private set

    fun listDevices(): List<UsbDeviceInfo> {
        val manager = usbManager ?: return emptyList()
        return manager.deviceList.values.map { device ->
            val isSerial = isKnownSerial(device)
            val isStorage = (0 until device.interfaceCount).any {
                device.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE
            }
            UsbDeviceInfo(
                deviceName = device.deviceName,
                deviceId = device.deviceId,
                vendorId = device.vendorId,
                productId = device.productId,
                productName = device.productName ?: "USB Device",
                manufacturerName = device.manufacturerName ?: "",
                deviceClass = device.deviceClass,
                isSerialAdapter = isSerial,
                isMassStorage = isStorage,
                hasPermission = manager.hasPermission(device)
            )
        }.sortedByDescending { it.isSerialAdapter }
    }

    fun requestPermission(deviceName: String) {
        val manager = usbManager ?: return
        val device = manager.deviceList[deviceName] ?: return
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val pi = PendingIntent.getBroadcast(
            context,
            device.deviceId,
            Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
            flags
        )
        manager.requestPermission(device, pi)
    }

    fun startSerialBridge(deviceName: String, preferredPort: Int = DEFAULT_SERIAL_PORT): Int {
        stopSerialBridge()
        val manager = usbManager ?: return 0
        val device = manager.deviceList[deviceName] ?: return 0
        if (!manager.hasPermission(device)) return 0

        val conn = manager.openDevice(device) ?: return 0
        val endpoints = findBulkPair(device) ?: run {
            conn.close()
            return 0
        }
        val (iface, inEp, outEp) = endpoints
        if (!conn.claimInterface(iface, true)) {
            conn.close()
            return 0
        }

        val server = runCatching {
            ServerSocket(preferredPort, 2, InetAddress.getByName("127.0.0.1"))
        }.getOrElse {
            runCatching {
                ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
            }.getOrNull()
        } ?: run {
            runCatching { conn.releaseInterface(iface) }
            runCatching { conn.close() }
            return 0
        }

        usbConn = conn
        usbIface = iface
        serverSocket = server
        serialBridgePort = server.localPort
        bridgedDeviceName = deviceName
        bridgeRunning.set(true)

        bridgeThread = Thread {
            while (bridgeRunning.get()) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                pumpClient(client, conn, inEp, outEp)
            }
        }.apply {
            isDaemon = true
            name = "3hp-usb-serial"
            start()
        }
        return serialBridgePort
    }

    private fun pumpClient(
        client: Socket,
        conn: UsbDeviceConnection,
        inEp: UsbEndpoint,
        outEp: UsbEndpoint
    ) {
        val active = AtomicBoolean(true)
        activeClient = client
        val usbToTcp = Thread {
            val buf = ByteArray(1024)
            try {
                val out = client.getOutputStream()
                var errStreak = 0
                while (bridgeRunning.get() && active.get()) {
                    val n = conn.bulkTransfer(inEp, buf, buf.size, 250)
                    if (n > 0) {
                        errStreak = 0
                        out.write(buf, 0, n)
                        out.flush()
                    } else if (n < 0) {
                        errStreak++
                        if (errStreak >= 20) break
                        Thread.sleep(20L)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                active.set(false)
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            val input = client.getInputStream()
            val buf = ByteArray(1024)
            while (bridgeRunning.get() && active.get()) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                val sent = conn.bulkTransfer(outEp, buf, n, 250)
                if (sent < 0) break
            }
        } catch (_: Throwable) {
        } finally {
            active.set(false)
            if (activeClient === client) activeClient = null
            usbToTcp.interrupt()
            runCatching { client.close() }
        }
    }

    fun stopSerialBridge() {
        bridgeRunning.set(false)
        serialBridgePort = 0
        bridgedDeviceName = null
        runCatching { activeClient?.close() }
        activeClient = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        bridgeThread?.interrupt()
        bridgeThread = null
        val conn = usbConn
        val iface = usbIface
        if (conn != null && iface != null) {
            runCatching { conn.releaseInterface(iface) }
        }
        runCatching { conn?.close() }
        usbConn = null
        usbIface = null
    }

    fun isLocalAdbListening(port: Int = 5037): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), 300)
                true
            }
        }.getOrDefault(false)

    private fun findBulkPair(device: UsbDevice): Triple<UsbInterface, UsbEndpoint, UsbEndpoint>? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null
            for (j in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(j)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep else outEp = ep
                }
            }
            if (inEp != null && outEp != null) {
                return Triple(iface, inEp, outEp)
            }
        }
        return null
    }

    private fun isKnownSerial(device: UsbDevice): Boolean {
        if (device.deviceClass == UsbConstants.USB_CLASS_COMM || device.vendorId in SERIAL_VENDORS) {
            return true
        }
        return (0 until device.interfaceCount).any {
            val cls = device.getInterface(it).interfaceClass
            cls == UsbConstants.USB_CLASS_COMM || cls == UsbConstants.USB_CLASS_CDC_DATA
        }
    }

    companion object {
        const val ACTION_USB_PERMISSION = "com.munumaJlu3m.linux3hp.USB_PERMISSION"
        const val DEFAULT_SERIAL_PORT = 4720
        private val SERIAL_VENDORS = setOf(0x0403, 0x10C4, 0x1A86, 0x2341, 0x2A03, 0x303A, 0x067B)
    }
}
