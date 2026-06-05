package com.emc.emc_shippingscanner

import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.emc.emc_shippingscanner.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = getSharedPreferences("settings", MODE_PRIVATE)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Настройки"

        loadCurrentSettings()

        binding.btnSave.setOnClickListener {
            saveSettings()
        }
    }

    private fun loadCurrentSettings() {
        val currentUrl = prefs.getString("server_url", "") ?: ""
        binding.etServerUrl.setText(currentUrl)
    }

    private fun saveSettings() {
        var newUrl = binding.etServerUrl.text.toString().trim()

        if (newUrl.isEmpty()) {
            binding.etServerUrl.error = "Введите адрес сервера"
            return
        }

        if (!newUrl.startsWith("http://") && !newUrl.startsWith("https://")) {
            newUrl = "http://$newUrl"
        }

        if (!newUrl.endsWith("/")) {
            newUrl += "/"
        }

        prefs.edit().putString("server_url", newUrl).apply()

        Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}