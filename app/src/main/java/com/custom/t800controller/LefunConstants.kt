package com.custom.t800controller

import java.util.UUID

object LefunConstants {
    val UUID_SERVICE_LEFUN: UUID = UUID.fromString("000018d0-0000-1000-8000-00805f9b34fb")
    val UUID_CHARACTERISTIC_WRITE: UUID = UUID.fromString("00002d01-0000-1000-8000-00805f9b34fb")
    val UUID_CHARACTERISTIC_NOTIFY: UUID = UUID.fromString("00002d00-0000-1000-8000-00805f9b34fb")
    val UUID_CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val CMD_REQUEST_ID: Byte = 0xAB.toByte()
    const val CMD_PPG_START: Byte = 0x0F
    const val CMD_PPG_RESULT: Byte = 0x10

    const val PPG_TYPE_HEART_RATE: Byte = 0x00
    const val PPG_TYPE_BLOOD_PRESSURE: Byte = 0x01
    const val PPG_TYPE_BLOOD_OXYGEN: Byte = 0x02
}
