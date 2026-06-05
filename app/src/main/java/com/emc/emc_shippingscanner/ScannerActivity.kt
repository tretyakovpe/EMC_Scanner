package com.emc.emc_shippingscanner

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ScannerActivity : AppCompatActivity() {

    private var shipmentId = 0
    private var shipmentNumber = ""
    private var isScanning = true
    private var isPaused = false  // Пауза после сканирования
    private var imageAnalysis: ImageAnalysis? = null
    private var cameraProvider: ProcessCameraProvider? = null

    // Список отсканированных labelNumber
    private val scannedLabels = mutableListOf<String>()

    // UI
    private lateinit var tvScannedCount: TextView
    private lateinit var btnShowScannedList: Button
    private lateinit var tvShipmentInfo: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scanner)

        shipmentId = intent.getIntExtra("shipment_id", 0)
        shipmentNumber = intent.getStringExtra("shipment_number") ?: ""

        if (shipmentId == 0) {
            Toast.makeText(this, "Ошибка: нет ID отгрузки", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        // Настройка тулбара
        val toolbar = findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.title = "Сканирование: $shipmentNumber"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        fetchScannedList()
        // UI элементы
        tvShipmentInfo = findViewById(R.id.tvShipmentInfo)
        tvScannedCount = findViewById(R.id.tvScannedCount)
        btnShowScannedList = findViewById(R.id.btnShowScannedList)

        tvShipmentInfo.text = "Отгрузка №$shipmentNumber"
        updateScannedCount()

        btnShowScannedList.setOnClickListener {
            showScannedListDialog()
        }

        if (checkCameraPermission()) {
            startCamera()
        }
    }

    private fun updateScannedCount() {
        tvScannedCount.text = "${scannedLabels.size}"
        btnShowScannedList.text = "Показать отсканированные (${scannedLabels.size})"
    }

    private fun showScannedListDialog() {
        if (scannedLabels.isEmpty()) {
            Toast.makeText(this, "Нет отсканированных позиций", Toast.LENGTH_SHORT).show()
            return
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_scanned_list, null)
        val rvList = dialogView.findViewById<RecyclerView>(R.id.rvScannedList)

        rvList.layoutManager = LinearLayoutManager(this)
        rvList.adapter = ScannedLabelsAdapter(scannedLabels)

        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Закрыть", null)
            .show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun checkCameraPermission(): Boolean {
        return if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                100
            )
            false
        } else {
            true
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            Toast.makeText(this, "Камера нужна для сканирования", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            cameraProvider = cameraProviderFuture.get()

            val previewView: PreviewView = findViewById(R.id.previewView)

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageAnalysis?.setAnalyzer(ContextCompat.getMainExecutor(this)) { imageProxy ->
                if (!isScanning || isPaused) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                val image = InputImage.fromMediaImage(
                    imageProxy.image!!,
                    imageProxy.imageInfo.rotationDegrees
                )
                val scanner = BarcodeScanning.getClient()

                scanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        for (barcode in barcodes) {
                            val qrCode = barcode.rawValue
                            if (!qrCode.isNullOrEmpty()) {
                                scanner.close()
                                imageProxy.close()
                                onQrScanned(qrCode)
                                return@addOnSuccessListener
                            }
                        }
                        imageProxy.close()
                    }
                    .addOnFailureListener {
                        imageProxy.close()
                    }
            }

            cameraProvider?.bindToLifecycle(
                this,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageAnalysis
            )

        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCamera() {
        isScanning = false
        imageAnalysis?.clearAnalyzer()
        imageAnalysis = null
        cameraProvider?.unbindAll()
        cameraProvider = null
    }

    private fun pauseScanning(durationMs: Long = 1000) {
        isPaused = true
        Handler(Looper.getMainLooper()).postDelayed({
            isPaused = false
        }, durationMs)
    }

    private fun vibrateSuccess() {
        val vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            vibrator.vibrate(150)
        }
    }

    private fun vibrateError() {
        val vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val pattern = longArrayOf(0, 500, 300, 500)
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            vibrator.vibrate(longArrayOf(0, 500, 300, 500), -1)
        }
    }

    private fun parseHUCode(code: String): ParsedCode? {
        if (!code.startsWith("3OS")) return null
        if (code.length < 3 + 10 + 12) return null

        val materialCode = code.substring(3, 3 + 10).trimEnd()
        val labelNumber = code.substring(3 + 10)

        return ParsedCode(materialCode, labelNumber)
    }

    private fun addToScannedList(labelNumber: String) {
        if (!scannedLabels.contains(labelNumber)) {
            scannedLabels.add(labelNumber)
            updateScannedCount()
        }
    }

    private fun onQrScanned(fullCode: String) {
        if (!isScanning || isPaused) return

        val parsed = parseHUCode(fullCode)
        if (parsed == null) {
            vibrateError()
            Toast.makeText(this, "✗ Неверный формат QR-кода", Toast.LENGTH_LONG).show()
            pauseScanning(500)
            return
        }

        vibrateSuccess()
        pauseScanning(1000)
        Toast.makeText(this, "Отправка...", Toast.LENGTH_SHORT).show()

        Thread {
            try {
                val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                val serverUrl = prefs.getString("server_url", "") ?: ""

                if (serverUrl.isEmpty()) {
                    runOnUiThread {
                        Toast.makeText(this@ScannerActivity, "Настройте сервер", Toast.LENGTH_LONG).show()
                    }
                    return@Thread
                }

                val url = URL("${serverUrl}api/scan/box")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                conn.connectTimeout = 10000
                conn.readTimeout = 10000

                val json = JSONObject().apply {
                    put("shipmentId", shipmentId)
                    put("materialCode", parsed.materialCode)
                    put("labelNumber", parsed.labelNumber)
                }

                conn.outputStream.write(json.toString().toByteArray())

                val responseCode = conn.responseCode
                val response = conn.inputStream.bufferedReader().readText()

                runOnUiThread {
                    if (responseCode == 200) {
                        try {
                            val jsonResponse = JSONObject(response)
                            val completed = jsonResponse.optBoolean("completed", false)
                            val message = jsonResponse.optString("message", "Успешно")

                            Toast.makeText(this@ScannerActivity, "✓ $message", Toast.LENGTH_SHORT).show()

                            if (completed) {
                                AlertDialog.Builder(this@ScannerActivity)
                                    .setTitle("Отгрузка завершена!")
                                    .setMessage("Все коробки отсканированы.\n$message")
                                    .setPositiveButton("OK") { _, _ -> finish() }
                                    .setCancelable(false)
                                    .show()
                            } else {
                                fetchScannedList()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(this@ScannerActivity, "✓ Отправлено", Toast.LENGTH_SHORT).show()
                            fetchScannedList()
                        }
                    } else {
                        Toast.makeText(this@ScannerActivity, "Ошибка: $responseCode", Toast.LENGTH_LONG).show()
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this@ScannerActivity, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
    private fun fetchScannedList() {
        Thread {
            try {
                val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                val serverUrl = prefs.getString("server_url", "") ?: ""

                if (serverUrl.isEmpty()) return@Thread

                val url = URL("${serverUrl}api/shipments/${shipmentId}/scanned")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000

                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().readText()
                    val jsonArray = org.json.JSONArray(response)

                    val list = mutableListOf<String>()
                    for (i in 0 until jsonArray.length()) {
                        list.add(jsonArray.getString(i))
                    }

                    runOnUiThread {
                        scannedLabels.clear()
                        scannedLabels.addAll(list)
                        updateScannedCount()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }
    override fun onDestroy() {
        super.onDestroy()
        stopCamera()
    }
}