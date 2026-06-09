package com.emc.emc_shippingscanner

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var adapter: ShipmentAdapter
    private lateinit var prefs: SharedPreferences
    private var shipments = listOf<Shipment>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val toolbar = findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)

        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

        supportActionBar?.title = "Активные отгрузки"
        prefs = getSharedPreferences("settings", MODE_PRIVATE)

        recyclerView = findViewById(R.id.recyclerView)
        swipeRefresh = findViewById(R.id.swipeRefreshLayout)

        adapter = ShipmentAdapter { shipment ->
            val intent = Intent(this, ScannerActivity::class.java)
            intent.putExtra("shipment_id", shipment.id)
            intent.putExtra("shipment_number", shipment.number)
            startActivity(intent)
        }

        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        swipeRefresh.setOnRefreshListener {
            loadShipments()
        }

        loadShipments()
    }

    private fun loadShipments() {
        swipeRefresh.isRefreshing = true

        Thread {
            try {
                val serverUrl = prefs.getString("server_url", "") ?: ""

                if (serverUrl.isEmpty()) {
                    runOnUiThread {
                        swipeRefresh.isRefreshing = false
                        Toast.makeText(this, "Настройте сервер в меню (три точки)", Toast.LENGTH_LONG).show()
                    }
                    return@Thread
                }

                val url = URL("${serverUrl}api/shipments?completed=false&done=false")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 10000

                val responseCode = conn.responseCode
                val response = if (responseCode == 200) {
                    conn.inputStream.bufferedReader().readText()
                } else {
                    conn.errorStream?.bufferedReader()?.readText() ?: "Ошибка $responseCode"
                }

                android.util.Log.d("MYAPP", "Ответ сервера: $response")

                val jsonArray = JSONArray(response)
                val list = mutableListOf<Shipment>()

                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    list.add(
                        Shipment(
                            id = obj.getInt("shipmentId"),
                            number = obj.getString("number"),
                            date = obj.getString("date"),
                            completed = obj.getBoolean("completed"),
                            done = obj.getBoolean("done"),
                            progress = obj.getInt("progress")
                        )
                    )
                }

                runOnUiThread {
                    shipments = list
                    adapter.submitList(shipments)
                    swipeRefresh.isRefreshing = false
                    if (list.isEmpty()) {
                        Toast.makeText(this, "Нет активных отгрузок", Toast.LENGTH_SHORT).show()
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    swipeRefresh.isRefreshing = false
                    Toast.makeText(this, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu?): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onResume() {
        super.onResume()
        loadShipments()
    }
}