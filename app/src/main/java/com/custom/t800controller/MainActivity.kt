package com.custom.t800controller

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity(), BleListener {

    private lateinit var bleManager: BleManager
    private lateinit var statusTextView: TextView
    private lateinit var resultTextView: TextView
    private lateinit var rawLogTextView: TextView
    private val PERMISSION_REQUEST_CODE = 101

    private val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        )
    } else {
        arrayOf(
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusTextView = findViewById(R.id.statusTextView)
        resultTextView = findViewById(R.id.resultTextView)
        rawLogTextView = findViewById(R.id.rawLogTextView)

        bleManager = BleManager(this, this)

        if (!hasPermissions()) {
            ActivityCompat.requestPermissions(this, requiredPermissions, PERMISSION_REQUEST_CODE)
        } else {
            setupUI()
        }
    }

    private fun setupUI() {
        findViewById<Button>(R.id.btnConnect).setOnClickListener {
            bleManager.startScan()
        }
        findViewById<Button>(R.id.btnHeartRate).setOnClickListener {
            bleManager.startMeasurement(LefunConstants.PPG_TYPE_HEART_RATE)
        }
        findViewById<Button>(R.id.btnSpo2).setOnClickListener {
            bleManager.startMeasurement(LefunConstants.PPG_TYPE_BLOOD_OXYGEN)
        }
        findViewById<Button>(R.id.btnBloodPressure).setOnClickListener {
            bleManager.startMeasurement(LefunConstants.PPG_TYPE_BLOOD_PRESSURE)
        }
    }

    private fun hasPermissions(): Boolean {
        return requiredPermissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            setupUI()
        } else {
            Toast.makeText(this, "Permissões de Bluetooth são obrigatórias.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStatusUpdate(status: String) {
        runOnUiThread { statusTextView.text = "Status: $status" }
    }

    override fun onResult(type: String, value: String) {
        runOnUiThread {
            statusTextView.text = "Status: Medição concluída"
            resultTextView.text = "$type: $value"
        }
    }

    override fun onRawData(hex: String) {
        runOnUiThread { rawLogTextView.text = "Último pacote recebido: $hex" }
    }

    override fun onError(message: String) {
        runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        super.onDestroy()
        bleManager.disconnect()
    }
}
