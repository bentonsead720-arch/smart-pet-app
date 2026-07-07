package com.smartpet.controller

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.nio.charset.Charset
import java.util.UUID

class MainActivity : Activity() {
    private companion object {
        private const val DEVICE_NAME = "SmartPet"
        private val SERVICE_UUID: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        private val RX_UUID: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        private val TX_UUID: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private const val PERMISSION_REQUEST_CODE = 1001
        private const val ENABLE_BLUETOOTH_REQUEST_CODE = 1002
        private const val SCAN_TIMEOUT_MS = 10_000L

        private const val STATUS_NOT_CONNECTED = "\u672a\u8fde\u63a5"
        private const val STATUS_SCANNING = "\u626b\u63cf\u4e2d"
        private const val STATUS_FOUND = "\u5df2\u53d1\u73b0 SmartPet"
        private const val STATUS_CONNECTING = "\u8fde\u63a5\u4e2d"
        private const val STATUS_CONNECTED = "\u5df2\u8fde\u63a5"
        private const val STATUS_DISCONNECTED = "\u5df2\u65ad\u5f00"
        private const val STATUS_NOT_FOUND = "\u672a\u53d1\u73b0\u8bbe\u5907"
        private const val STATUS_NEED_PERMISSION = "\u8bf7\u6388\u4e88\u84dd\u7259\u6743\u9650"
        private const val STATUS_BLUETOOTH_OFF = "\u84dd\u7259\u672a\u5f00\u542f"
        private const val STATUS_BLE_UNSUPPORTED = "\u4e0d\u652f\u6301 BLE"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val commandViews = mutableListOf<View>()

    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var logScrollView: ScrollView
    private lateinit var scanButton: Button
    private lateinit var connectButton: Button
    private lateinit var disconnectButton: Button
    private lateinit var customCommandEdit: EditText
    private lateinit var moodLabel: TextView

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var smartPetDevice: BluetoothDevice? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var scanning = false
    private var connected = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        setCommandControlsEnabled(false)
        setStatus(STATUS_NOT_CONNECTED)
        appendLog("Protocol: BLE UART, device=$DEVICE_NAME")
        appendLog("Service: $SERVICE_UUID")
        appendLog("RX write: $RX_UUID")
        appendLog("TX notify: $TX_UUID")

        if (!hasAllRequiredPermissions()) {
            setStatus(STATUS_NEED_PERMISSION)
            requestRequiredPermissions()
        } else {
            checkBluetoothReady(requestEnable = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopScan()
        closeGatt()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSION_REQUEST_CODE) {
            return
        }

        if (hasAllRequiredPermissions()) {
            appendLog("Bluetooth permission granted")
            setStatus(STATUS_NOT_CONNECTED)
            checkBluetoothReady(requestEnable = true)
        } else {
            setStatus(STATUS_NEED_PERMISSION)
            appendLog("Bluetooth permission denied")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ENABLE_BLUETOOTH_REQUEST_CODE) {
            if (checkBluetoothReady(requestEnable = false)) {
                setStatus(STATUS_NOT_CONNECTED)
                appendLog("Bluetooth enabled")
            } else {
                setStatus(STATUS_BLUETOOTH_OFF)
            }
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        statusView = TextView(this).apply {
            textSize = 20f
            text = STATUS_NOT_CONNECTED
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(statusView, matchWrap())

        root.addView(row(
            makeButton("\u626b\u63cf\u8bbe\u5907") { startScanForSmartPet() }.also { scanButton = it },
            makeButton("\u8fde\u63a5 SmartPet") { connectToSmartPet() }.also { connectButton = it },
            makeButton("\u65ad\u5f00\u8fde\u63a5") { disconnectSmartPet() }.also { disconnectButton = it }
        ))

        addSectionTitle(root, "\u5feb\u6377\u63a7\u5236")
        root.addView(row(
            commandButton("\u67e5\u8be2\u72b6\u6001", "status"),
            commandButton("\u5e2e\u52a9", "help"),
            commandButton("\u83b7\u53d6\u5929\u6c14", "weather")
        ))
        root.addView(row(
            commandButton("\u7761\u7720", "setslp true"),
            commandButton("\u5524\u9192", "setslp false")
        ))
        root.addView(row(
            commandButton("\u8bbe\u7f6e\u9971\u8179", "setful true"),
            commandButton("\u8bbe\u7f6e\u9965\u997f", "setful false")
        ))

        addMoodControl(root)
        addMotionButtons(root)
        addCustomCommand(root)
        addLogBox(root)

        val outerScroll = ScrollView(this).apply { addView(root) }
        setContentView(outerScroll)
        connectButton.isEnabled = false
        disconnectButton.isEnabled = false
    }

    private fun addMoodControl(root: LinearLayout) {
        addSectionTitle(root, "\u5fc3\u60c5\u63a7\u5236")
        moodLabel = TextView(this).apply {
            text = "setemo 5"
            textSize = 16f
        }
        root.addView(moodLabel, matchWrap())

        val seekBar = SeekBar(this).apply {
            max = 9
            progress = 4
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    moodLabel.text = "setemo ${progress + 1}"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val value = (seekBar?.progress ?: 4) + 1
                    sendCommand("setemo $value")
                }
            })
        }
        commandViews += seekBar
        root.addView(seekBar, matchWrap())
    }

    private fun addMotionButtons(root: LinearLayout) {
        addSectionTitle(root, "\u52a8\u4f5c\u63a7\u5236")
        root.addView(row(
            commandButton("Null", "setmot 0"),
            commandButton("Play", "setmot 1"),
            commandButton("Idle", "setmot 2")
        ))
        root.addView(row(
            commandButton("Tire", "setmot 3"),
            commandButton("Forward", "setmot 4")
        ))
    }

    private fun addCustomCommand(root: LinearLayout) {
        addSectionTitle(root, "\u81ea\u5b9a\u4e49\u547d\u4ee4")
        customCommandEdit = EditText(this).apply {
            hint = "\u8bf7\u8f93\u5165\u6587\u672c\u6307\u4ee4"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            maxLines = 1
        }
        commandViews += customCommandEdit
        root.addView(customCommandEdit, matchWrap())
        root.addView(row(commandButton("\u53d1\u9001", null) {
            sendCommand(customCommandEdit.text.toString())
        }))
    }

    private fun addLogBox(root: LinearLayout) {
        addSectionTitle(root, "\u63a5\u6536\u65e5\u5fd7")
        logView = TextView(this).apply {
            textSize = 14f
            setTextIsSelectable(true)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            text = ""
        }
        logScrollView = ScrollView(this).apply {
            setBackgroundColor(0xFFEFEFEF.toInt())
            addView(logView)
        }
        root.addView(logScrollView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(260)
        ).apply { topMargin = dp(6) })
    }

    private fun addSectionTitle(root: LinearLayout, title: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setPadding(0, dp(16), 0, dp(6))
        }, matchWrap())
    }

    private fun commandButton(label: String, command: String?, customAction: (() -> Unit)? = null): Button {
        val button = makeButton(label) {
            if (customAction != null) {
                customAction()
            } else if (command != null) {
                sendCommand(command)
            }
        }
        commandViews += button
        return button
    }

    private fun makeButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }
    }

    private fun row(vararg children: View): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for (child in children) {
                addView(child, LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    rightMargin = dp(6)
                    topMargin = dp(4)
                })
            }
        }
    }

    private fun matchWrap(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun setStatus(status: String) {
        runOnUiThread { statusView.text = status }
    }

    private fun appendLog(message: String) {
        runOnUiThread {
            logView.append(message.trimEnd() + "\n")
            logScrollView.post { logScrollView.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun setCommandControlsEnabled(enabled: Boolean) {
        runOnUiThread {
            commandViews.forEach { it.isEnabled = enabled }
            disconnectButton.isEnabled = enabled
            connectButton.isEnabled = !enabled && smartPetDevice != null
        }
    }

    private fun requiredRuntimePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun hasAllRequiredPermissions(): Boolean {
        return requiredRuntimePermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun requestRequiredPermissions() {
        requestPermissions(requiredRuntimePermissions(), PERMISSION_REQUEST_CODE)
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasBluetoothScanPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun checkBluetoothReady(requestEnable: Boolean): Boolean {
        if (!hasAllRequiredPermissions()) {
            setStatus(STATUS_NEED_PERMISSION)
            requestRequiredPermissions()
            return false
        }

        val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = manager.adapter
        val adapter = bluetoothAdapter
        if (adapter == null) {
            setStatus(STATUS_BLE_UNSUPPORTED)
            appendLog("BLE is not supported on this phone")
            return false
        }

        if (!hasBluetoothConnectPermission()) {
            setStatus(STATUS_NEED_PERMISSION)
            return false
        }

        if (!adapter.isEnabled) {
            setStatus(STATUS_BLUETOOTH_OFF)
            appendLog("Bluetooth is disabled")
            if (requestEnable) {
                startActivityForResult(
                    Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),
                    ENABLE_BLUETOOTH_REQUEST_CODE
                )
            }
            return false
        }

        return true
    }

    @SuppressLint("MissingPermission")
    private fun startScanForSmartPet() {
        if (!hasAllRequiredPermissions()) {
            setStatus(STATUS_NEED_PERMISSION)
            requestRequiredPermissions()
            return
        }
        if (!checkBluetoothReady(requestEnable = true)) {
            return
        }
        if (!hasBluetoothScanPermission()) {
            setStatus(STATUS_NEED_PERMISSION)
            return
        }

        stopScan()
        smartPetDevice = null
        connectButton.isEnabled = false
        setCommandControlsEnabled(false)
        setStatus(STATUS_SCANNING)
        appendLog("Scan started for $DEVICE_NAME")

        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            appendLog("BLE scanner unavailable")
            setStatus(STATUS_BLUETOOTH_OFF)
            return
        }

        scanning = true
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val scanFilters = listOf(
            ScanFilter.Builder()
                .setDeviceName(DEVICE_NAME)
                .build()
        )
        scanner.startScan(scanFilters, settings, scanCallback)

        mainHandler.postDelayed({
            if (scanning) {
                stopScan()
                if (smartPetDevice == null) {
                    setStatus(STATUS_NOT_FOUND)
                    appendLog("Device not found: $DEVICE_NAME")
                }
            }
        }, SCAN_TIMEOUT_MS)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        if (!scanning) {
            return
        }
        if (hasBluetoothScanPermission()) {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        }
        scanning = false
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val advertisedName = result.scanRecord?.deviceName
            val deviceName = if (hasBluetoothConnectPermission()) result.device.name else null
            if (advertisedName != DEVICE_NAME && deviceName != DEVICE_NAME) {
                return
            }

            smartPetDevice = result.device
            stopScan()
            runOnUiThread {
                setStatus(STATUS_FOUND)
                connectButton.isEnabled = true
                appendLog("Found SmartPet: ${result.device.address}")
            }
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            setStatus(STATUS_NOT_CONNECTED)
            appendLog("Scan failed: $errorCode")
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToSmartPet() {
        val device = smartPetDevice
        if (device == null) {
            setStatus(STATUS_NOT_FOUND)
            appendLog("No SmartPet device selected. Scan first.")
            return
        }
        if (!checkBluetoothReady(requestEnable = true)) {
            return
        }
        if (!hasBluetoothConnectPermission()) {
            setStatus(STATUS_NEED_PERMISSION)
            return
        }

        stopScan()
        closeGatt()
        setStatus(STATUS_CONNECTING)
        appendLog("Connecting to SmartPet")

        bluetoothGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(this, false, gattCallback)
        }
    }

    @SuppressLint("MissingPermission")
    private fun disconnectSmartPet() {
        stopScan()
        appendLog("Disconnect requested")
        bluetoothGatt?.disconnect()
        closeGatt()
        connected = false
        setCommandControlsEnabled(false)
        setStatus(STATUS_DISCONNECTED)
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        bluetoothGatt?.close()
        bluetoothGatt = null
        rxCharacteristic = null
        txCharacteristic = null
        connected = false
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connected = true
                setStatus(STATUS_CONNECTED)
                appendLog("GATT connected, discovering services")
                gatt.discoverServices()
                return
            }

            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connected = false
                if (bluetoothGatt == gatt) {
                    bluetoothGatt = null
                    rxCharacteristic = null
                    txCharacteristic = null
                }
                gatt.close()
                setCommandControlsEnabled(false)
                setStatus(STATUS_DISCONNECTED)
                appendLog("GATT disconnected: status=$status")
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                appendLog("Service discovery failed: status=$status")
                setCommandControlsEnabled(false)
                return
            }

            val service = gatt.getService(SERVICE_UUID)
            if (service == null) {
                appendLog("SmartPet service not found")
                setCommandControlsEnabled(false)
                return
            }

            val rx = service.getCharacteristic(RX_UUID)
            val tx = service.getCharacteristic(TX_UUID)
            if (rx == null || tx == null) {
                appendLog("RX or TX characteristic not found")
                setCommandControlsEnabled(false)
                return
            }

            rxCharacteristic = rx
            txCharacteristic = tx
            appendLog("SmartPet service ready")
            setCommandControlsEnabled(true)
            enableTxNotify(gatt, tx)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (descriptor.uuid == CCCD_UUID) {
                appendLog(if (status == BluetoothGatt.GATT_SUCCESS) "TX Notify enabled" else "TX Notify enable failed: $status")
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                appendLog("Write failed: status=$status")
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleNotification(characteristic.uuid, value)
        }

        @Deprecated("Deprecated in Android 13")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            handleNotification(characteristic.uuid, characteristic.value ?: ByteArray(0))
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableTxNotify(gatt: BluetoothGatt, tx: BluetoothGattCharacteristic) {
        if (!hasBluetoothConnectPermission()) {
            setStatus(STATUS_NEED_PERMISSION)
            return
        }

        val notificationSet = gatt.setCharacteristicNotification(tx, true)
        val cccd = tx.getDescriptor(CCCD_UUID)
        if (!notificationSet || cccd == null) {
            appendLog("TX Notify descriptor unavailable")
            return
        }

        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == 0
        } else {
            @Suppress("DEPRECATION")
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(cccd)
        }

        if (!started) {
            appendLog("TX Notify enable request failed")
        }
    }

    private fun handleNotification(uuid: UUID, value: ByteArray) {
        if (uuid != TX_UUID) {
            return
        }
        val text = value.toString(Charset.forName("UTF-8")).trimEnd('\r', '\n')
        appendLog("RX: $text")
    }

    @SuppressLint("MissingPermission")
    private fun sendCommand(command: String) {
        val text = command.trim()
        if (text.isEmpty()) {
            appendLog("TX skipped: empty command")
            return
        }

        val gatt = bluetoothGatt
        val rx = rxCharacteristic
        if (!connected || gatt == null || rx == null) {
            appendLog("TX failed, not connected: $text")
            return
        }
        if (!hasBluetoothConnectPermission()) {
            setStatus(STATUS_NEED_PERMISSION)
            appendLog("TX failed, missing BLUETOOTH_CONNECT permission")
            return
        }

        appendLog("TX: $text")
        val bytes = text.toByteArray(Charsets.UTF_8)
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(rx, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == 0
        } else {
            @Suppress("DEPRECATION")
            rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            rx.value = bytes
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(rx)
        }

        if (!ok) {
            appendLog("Write request failed")
        }
    }
}
