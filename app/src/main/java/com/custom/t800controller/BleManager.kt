package com.custom.t800controller

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log

@SuppressLint("MissingPermission")
class BleManager(private val context: Context, private val listener: BleListener) {

    private var bluetoothGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private val handler = Handler(Looper.getMainLooper())
    private var isScanning = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            val device = result?.device ?: return
            val name = device.name ?: result.scanRecord?.deviceName ?: ""
            val hasLefunService = result.scanRecord?.serviceUuids?.contains(
                ParcelUuid(LefunConstants.UUID_SERVICE_LEFUN)
            ) == true

            if (name.contains("T800", ignoreCase = true) ||
                name.contains("eWatch", ignoreCase = true) ||
                hasLefunService
            ) {
                Log.d("BleManager", "Dispositivo encontrado: $name (${device.address})")
                stopScan()
                connectToDevice(device)
            }
        }
    }

    fun startScan() {
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = bluetoothManager.adapter
        if (adapter == null || !adapter.isEnabled) {
            listener.onError("Ative o Bluetooth antes de continuar.")
            return
        }
        if (isScanning) return

        isScanning = true
        listener.onStatusUpdate("Procurando T800 / eWatch...")
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        adapter.bluetoothLeScanner?.startScan(null, settings, scanCallback)
        handler.postDelayed({
            if (isScanning) {
                stopScan()
                listener.onStatusUpdate("Relógio não encontrado. Tente novamente.")
            }
        }, 12000)
    }

    private fun stopScan() {
        if (!isScanning) return
        isScanning = false
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothManager.adapter?.bluetoothLeScanner?.stopScan(scanCallback)
    }

    private fun connectToDevice(device: BluetoothDevice) {
        bluetoothGatt?.close()
        listener.onStatusUpdate("Conectando a ${device.name ?: device.address}...")
        bluetoothGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                listener.onStatusUpdate("Conectado. Lendo serviços...")
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                listener.onStatusUpdate("Desconectado")
                writeCharacteristic = null
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onError("Falha ao descobrir serviços BLE.")
                return
            }

            val service = gatt.getService(LefunConstants.UUID_SERVICE_LEFUN)
            if (service == null) {
                listener.onError("Serviço Lefun (18d0) não encontrado neste dispositivo.")
                return
            }

            writeCharacteristic = service.getCharacteristic(LefunConstants.UUID_CHARACTERISTIC_WRITE)
            val notifyCharacteristic = service.getCharacteristic(LefunConstants.UUID_CHARACTERISTIC_NOTIFY)

            if (notifyCharacteristic != null) {
                gatt.setCharacteristicNotification(notifyCharacteristic, true)
                val descriptor = notifyCharacteristic.getDescriptor(LefunConstants.UUID_CCCD)
                if (descriptor != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(descriptor)
                    }
                }
            }
            listener.onStatusUpdate("Pronto para medir!")
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == LefunConstants.UUID_CHARACTERISTIC_NOTIFY) {
                handleNotification(value)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                characteristic.uuid == LefunConstants.UUID_CHARACTERISTIC_NOTIFY
            ) {
                @Suppress("DEPRECATION")
                handleNotification(characteristic.value)
            }
        }
    }

    private fun handleNotification(data: ByteArray) {
        val hexString = data.joinToString(" ") { "%02X".format(it) }
        listener.onRawData(hexString)

        if (data.size < 5 || data[0] != 0x5A.toByte()) return
        val commandId = data[2]
        if (commandId == LefunConstants.CMD_PPG_RESULT) {
            val ppgType = data[3]
            val value1 = data[4].toInt() and 0xFF
            when (ppgType) {
                LefunConstants.PPG_TYPE_HEART_RATE -> listener.onResult("Batimentos", "$value1 bpm")
                LefunConstants.PPG_TYPE_BLOOD_OXYGEN -> listener.onResult("SpO2", "$value1 %")
                LefunConstants.PPG_TYPE_BLOOD_PRESSURE -> {
                    if (data.size > 5) {
                        val value2 = data[5].toInt() and 0xFF
                        listener.onResult("Pressão Arterial", "$value1/$value2 mmHg")
                    }
                }
            }
        }
    }

    fun startMeasurement(ppgType: Byte) {
        val gatt = bluetoothGatt ?: run {
            listener.onError("Conecte-se ao relógio primeiro.")
            return
        }
        val char = writeCharacteristic ?: run {
            listener.onError("Característica de comando indisponível.")
            return
        }

        val command = createCommand(ppgType)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(char, command, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            char.value = command
            char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(char)
        }
        listener.onStatusUpdate("Medindo... mantenha o relógio no pulso.")
    }

    private fun createCommand(ppgType: Byte): ByteArray {
        val payload = byteArrayOf(
            LefunConstants.CMD_REQUEST_ID,
            0x05,
            LefunConstants.CMD_PPG_START,
            ppgType
        )
        return payload + calculateChecksum(payload)
    }

    private fun calculateChecksum(data: ByteArray): Byte {
        var checksum = 0
        for (byte in data) {
            var b = byte.toInt()
            for (j in 0..7) {
                checksum = if (((b xor checksum) and 1) == 0) {
                    checksum shr 1
                } else {
                    ((checksum xor 0x18) shr 1) or 0x80
                }
                b = b shr 1
            }
        }
        return checksum.toByte()
    }

    fun disconnect() {
        stopScan()
        bluetoothGatt?.close()
        bluetoothGatt = null
        listener.onStatusUpdate("Desconectado")
    }
}

interface BleListener {
    fun onStatusUpdate(status: String)
    fun onResult(type: String, value: String)
    fun onRawData(hex: String)
    fun onError(message: String)
}
