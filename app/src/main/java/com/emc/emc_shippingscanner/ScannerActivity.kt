package com.emc.emc_shippingscanner

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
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
    private var isPaused = false
    private var imageAnalysis: ImageAnalysis? = null
    private var cameraProvider: ProcessCameraProvider? = null

    // UI
    private lateinit var rvMaterials: RecyclerView
    private lateinit var materialAdapter: MaterialAdapter
    private var materials = mutableListOf<MaterialItem>()

    // Прогресс диалог
    private var progressDialog: AlertDialog? = null
    private var currentDialog: AlertDialog? = null  // для отслеживания текущего диалога

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scanner)

        shipmentId = intent.getIntExtra("shipment_id", 0)
        shipmentNumber = intent.getStringExtra("shipment_number") ?: ""

        if (shipmentId == 0) {
            showErrorDialog("Ошибка", "ID отгрузки не найден")
            finish()
            return
        }

        // Настройка тулбара
        val toolbar = findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.title = "Сканирование: $shipmentNumber"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        // Настройка RecyclerView для материалов
        rvMaterials = findViewById(R.id.rvMaterials)
        rvMaterials.layoutManager = LinearLayoutManager(this)

        materialAdapter = MaterialAdapter(materials) { material ->
            showLabelsDialog(material)
        }
        rvMaterials.adapter = materialAdapter

        // Загружаем данные с сервера
        loadMaterialsFromServer()

        if (checkCameraPermission()) {
            startCamera()
        }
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
            showErrorDialog("Ошибка", "Разрешение на камеру не получено")
            finish()
        }
    }

    @androidx.camera.core.ExperimentalGetImage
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

    private fun pauseCamera() {
        isPaused = true
    }

    private fun resumeCamera() {
        isPaused = false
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

    private fun onQrScanned(fullCode: String) {
        if (!isScanning || isPaused) return

        val parsed = parseHUCode(fullCode)
        if (parsed == null) {
            vibrateError()
            pauseCamera()
            showErrorDialog(
                "Неверный формат QR-кода",
                "QR-код должен начинаться с '3OS'\n\nПолучено: $fullCode"
            )
            return
        }

        // Ищем материал в локальном списке
        val material = materials.find { it.materialCode == parsed.materialCode }
        if (material == null) {
            vibrateError()
            pauseCamera()
            showErrorDialog(
                "Материал не найден",
                "Материал ${parsed.materialCode} отсутствует в текущей отгрузке"
            )
            return
        }

        // Проверяем дубликат
        if (material.scannedLabels.contains(parsed.labelNumber)) {
            vibrateError()
            pauseCamera()
            showConfirmationDialog(
                title = "Коробка уже отсканирована",
                message = "Коробка: ${parsed.labelNumber}\nМатериал: ${parsed.materialCode}\n\nПодтвердить повторное сканирование?",
                onConfirm = {
                    sendToServerAndUpdate(material, parsed, isDuplicate = true)
                },
                onCancel = {
                    resumeCamera()
                }
            )
            return
        }

        // Нормальное сканирование
        sendToServerAndUpdate(material, parsed, isDuplicate = false)
    }

    private fun sendToServerAndUpdate(material: MaterialItem, parsed: ParsedCode, isDuplicate: Boolean) {
        pauseCamera()
        showProgressDialog("Отправка на сервер...")

        Thread {
            try {
                val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                val serverUrl = prefs.getString("server_url", "") ?: ""
                if (serverUrl.isEmpty()) {
                    runOnUiThread {
                        dismissProgressDialog()
                        showErrorDialog("Ошибка", "Настройте адрес сервера в меню")
                        resumeCamera()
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
                    dismissProgressDialog()

                    if (responseCode == 200) {
                        val jsonResponse = JSONObject(response)
                        val completed = jsonResponse.optBoolean("completed", false)
                        val message = jsonResponse.optString("message", "Успешно")

                        vibrateSuccess()

                        // Обновляем локальные данные (только если это не дубликат)
                        if (!isDuplicate) {
                            material.scannedBoxes++
                            material.scannedLabels.add(parsed.labelNumber)
                            materialAdapter.notifyDataSetChanged()
                        }

                        // Проверяем, завершён ли материал (только если не дубликат)
                        if (!isDuplicate && material.scannedBoxes >= material.boxes) {
                            pauseCamera()
                            showMaterialCompleteDialog(material.materialCode)
                        } else {
                            // Показываем сообщение об успехе
                            pauseCamera()
                            showSuccessDialog(
                                title = "✓ Успешно",
                                message = "$message\n\nМатериал: ${parsed.materialCode}\nКоробка: ${parsed.labelNumber}"
                            )
                        }

                        // Проверяем, завершена ли отгрузка
                        val allCompleted = materials.all { it.scannedBoxes >= it.boxes }
                        if (allCompleted) {
                            pauseCamera()
                            showCompletionDialog()
                            return@runOnUiThread
                        }

                    } else {
                        vibrateError()
                        pauseCamera()
                        showErrorDialog(
                            "Ошибка сервера",
                            "Код: $responseCode\n\nПопробуйте ещё раз"
                        )
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    dismissProgressDialog()
                    vibrateError()
                    pauseCamera()
                    showErrorDialog("Ошибка", e.message ?: "Неизвестная ошибка")
                }
            }
        }.start()
    }

    private fun loadMaterialsFromServer() {
        showProgressDialog("Загрузка данных...")

        Thread {
            try {
                val prefs = getSharedPreferences("settings", MODE_PRIVATE)
                val serverUrl = prefs.getString("server_url", "") ?: ""

                if (serverUrl.isEmpty()) {
                    runOnUiThread {
                        dismissProgressDialog()
                        showErrorDialog("Ошибка", "Настройте адрес сервера в меню")
                    }
                    return@Thread
                }

                val url = URL("${serverUrl}api/shipments/$shipmentId")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000

                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().readText()
                    val json = org.json.JSONObject(response)
                    val detailsArray = json.getJSONArray("details")

                    val list = mutableListOf<MaterialItem>()
                    for (i in 0 until detailsArray.length()) {
                        val obj = detailsArray.getJSONObject(i)
                        list.add(
                            MaterialItem(
                                materialCode = obj.getString("materialCode"),
                                boxes = obj.getInt("boxes"),
                                scannedBoxes = obj.getInt("scannedBoxes"),
                                scannedLabels = mutableListOf()
                            )
                        )
                    }

                    runOnUiThread {
                        materials.clear()
                        materials.addAll(list)
                        materialAdapter.notifyDataSetChanged()
                        dismissProgressDialog()
                        resumeCamera()
                    }
                } else {
                    runOnUiThread {
                        dismissProgressDialog()
                        showErrorDialog("Ошибка загрузки", "Код: ${conn.responseCode}")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    dismissProgressDialog()
                    showErrorDialog("Ошибка", e.message ?: "Не удалось загрузить данные")
                }
            }
        }.start()
    }

    private fun showLabelsDialog(material: MaterialItem) {
        if (material.scannedLabels.isEmpty()) {
            pauseCamera()
            showInfoDialog(
                "Нет отсканированных коробок",
                "Для материала ${material.materialCode} ещё не отсканировано ни одной коробки"
            )
            return
        }

        pauseCamera()

        val dialogView = layoutInflater.inflate(R.layout.dialog_scanned_list, null)
        val rvList = dialogView.findViewById<RecyclerView>(R.id.rvScannedList)

        rvList.layoutManager = LinearLayoutManager(this)
        rvList.adapter = ScannedLabelsAdapter(material.scannedLabels)

        AlertDialog.Builder(this)
            .setTitle("Коробки: ${material.materialCode}")
            .setMessage("Отсканировано: ${material.scannedBoxes} из ${material.boxes}")
            .setView(dialogView)
            .setPositiveButton("Закрыть") { _, _ ->
                resumeCamera()
            }
            .setOnCancelListener {
                resumeCamera()
            }
            .show()
    }

    // ==================== ДИАЛОГИ ====================

    private fun showConfirmationDialog(title: String, message: String, onConfirm: () -> Unit, onCancel: () -> Unit = {}) {
        currentDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Подтвердить") { _, _ ->
                onConfirm()
                currentDialog = null
            }
            .setNegativeButton("Отмена") { _, _ ->
                vibrateError()
                onCancel()
                currentDialog = null
                Toast.makeText(this, "Операция отменена", Toast.LENGTH_SHORT).show()
            }
            .setOnCancelListener {
                onCancel()
                currentDialog = null
            }
            .setCancelable(false)
            .show()
    }

    private fun showErrorDialog(title: String, message: String) {
        currentDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK") { _, _ ->
                resumeCamera()
                currentDialog = null
            }
            .setOnCancelListener {
                resumeCamera()
                currentDialog = null
            }
            .show()
    }

    private fun showSuccessDialog(title: String, message: String) {
        currentDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK") { _, _ ->
                resumeCamera()
                currentDialog = null
            }
            .setOnCancelListener {
                resumeCamera()
                currentDialog = null
            }
            .show()
    }

    private fun showInfoDialog(title: String, message: String) {
        currentDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK") { _, _ ->
                resumeCamera()
                currentDialog = null
            }
            .setOnCancelListener {
                resumeCamera()
                currentDialog = null
            }
            .show()
    }

    private fun showMaterialCompleteDialog(materialCode: String) {
        currentDialog = AlertDialog.Builder(this)
            .setTitle("🎉 Материал завершён!")
            .setMessage("Все коробки для материала $materialCode отсканированы")
            .setPositiveButton("Отлично") { _, _ ->
                resumeCamera()
                currentDialog = null
            }
            .setOnCancelListener {
                resumeCamera()
                currentDialog = null
            }
            .show()
    }

    private fun showCompletionDialog() {
        currentDialog = AlertDialog.Builder(this)
            .setTitle("🏆 Отгрузка завершена!")
            .setMessage("Все материалы отсканированы полностью")
            .setPositiveButton("Закрыть") { _, _ ->
                finish()
            }
            .setCancelable(false)
            .show()
    }

    private fun showProgressDialog(message: String) {
        progressDialog = AlertDialog.Builder(this)
            .setTitle("Подождите")
            .setMessage(message)
            .setCancelable(false)
            .show()
    }

    private fun dismissProgressDialog() {
        progressDialog?.dismiss()
        progressDialog = null
    }

    override fun onDestroy() {
        super.onDestroy()
        stopCamera()
        dismissProgressDialog()
        currentDialog?.dismiss()
    }
}