package com.askenterprises.orderwatcher

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.work.*
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var statusText: TextView
    private lateinit var numberInput: EditText
    private lateinit var modeSpinner: Spinner
    private lateinit var phoneIdInput: EditText
    private lateinit var tokenInput: EditText
    private lateinit var callMeBotInput: EditText
    private lateinit var summaryTimeInput: EditText
    private lateinit var alertNew: CheckBox
    private lateinit var alertCancelled: CheckBox
    private lateinit var alertReturn: CheckBox
    private lateinit var alertShipped: CheckBox
    private lateinit var alertDelivered: CheckBox
    private lateinit var alertSummary: CheckBox

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        statusText = findViewById(R.id.statusText)
        numberInput = findViewById(R.id.numberInput)
        modeSpinner = findViewById(R.id.modeSpinner)
        phoneIdInput = findViewById(R.id.phoneIdInput)
        tokenInput = findViewById(R.id.tokenInput)
        callMeBotInput = findViewById(R.id.callMeBotInput)
        summaryTimeInput = findViewById(R.id.summaryTimeInput)
        alertNew = findViewById(R.id.alertNew)
        alertCancelled = findViewById(R.id.alertCancelled)
        alertReturn = findViewById(R.id.alertReturn)
        alertShipped = findViewById(R.id.alertShipped)
        alertDelivered = findViewById(R.id.alertDelivered)
        alertSummary = findViewById(R.id.alertSummary)
        val prefs = getSharedPreferences("watcher", MODE_PRIVATE)
        numberInput.setText(prefs.getString("whatsappNumber", ""))
        phoneIdInput.setText(prefs.getString("cloudPhoneId", ""))
        tokenInput.setText(prefs.getString("cloudToken", ""))
        callMeBotInput.setText(prefs.getString("callmebotKey", ""))
        summaryTimeInput.setText(prefs.getString("summaryTime", "21:00"))
        alertNew.isChecked = prefs.getBoolean("alertNew", true)
        alertCancelled.isChecked = prefs.getBoolean("alertCancelled", true)
        alertReturn.isChecked = prefs.getBoolean("alertReturn", true)
        alertShipped.isChecked = prefs.getBoolean("alertShipped", true)
        alertDelivered.isChecked = prefs.getBoolean("alertDelivered", true)
        alertSummary.isChecked = prefs.getBoolean("alertSummary", true)
        val modes = arrayOf("wa.me - Tap Send", "WhatsApp Cloud API - Automatic", "CallMeBot - Automatic")
        modeSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, modes)
        modeSpinner.setSelection(prefs.getInt("whatsappMode", 0))
        webView = findViewById(R.id.webView)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.webViewClient = object : WebViewClient() { override fun onPageFinished(view: WebView?, url: String?) { statusText.text = "Seller Hub loaded: $url" } }
        webView.loadUrl("https://seller.flipkart.com/dashboard")
        findViewById<Button>(R.id.saveBtn).setOnClickListener {
            prefs.edit().apply {
                putString("whatsappNumber", numberInput.text.toString().replace(Regex("[^0-9]"), ""))
                putInt("whatsappMode", modeSpinner.selectedItemPosition)
                putString("cloudPhoneId", phoneIdInput.text.toString().trim())
                putString("cloudToken", tokenInput.text.toString().trim())
                putString("callmebotKey", callMeBotInput.text.toString().trim())
                putString("summaryTime", summaryTimeInput.text.toString().trim().ifEmpty { "21:00" })
                putBoolean("alertNew", alertNew.isChecked)
                putBoolean("alertCancelled", alertCancelled.isChecked)
                putBoolean("alertReturn", alertReturn.isChecked)
                putBoolean("alertShipped", alertShipped.isChecked)
                putBoolean("alertDelivered", alertDelivered.isChecked)
                putBoolean("alertSummary", alertSummary.isChecked)
                apply()
            }
            Toast.makeText(this, "Saved!", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.startBtn).setOnClickListener {
            val work = PeriodicWorkRequestBuilder<OrderWorker>(15, TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(this).enqueueUniquePeriodicWork("orderWatcher", ExistingPeriodicWorkPolicy.UPDATE, work)
            statusText.text = "Watching started - New + Cancelled + Returns + Shipped + Delivered + Daily Summary"
            Toast.makeText(this, "Watching started", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.stopBtn).setOnClickListener { WorkManager.getInstance(this).cancelUniqueWork("orderWatcher"); statusText.text = "Watching stopped" }
        findViewById<Button>(R.id.checkNowBtn).setOnClickListener { WorkManager.getInstance(this).enqueue(OneTimeWorkRequestBuilder<OrderWorker>().build()); Toast.makeText(this, "Checking now...", Toast.LENGTH_SHORT).show() }
        findViewById<Button>(R.id.testBtn).setOnClickListener {
            val num = prefs.getString("whatsappNumber", "") ?: ""
            if (num.isEmpty()) { Toast.makeText(this, "Enter WhatsApp number first", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            WhatsAppSender.send(this, num, "TEST - Order Watcher v2.2\n\nNEW ORDER\nOrder ID: OD1234567890\nProduct: Storage Jar Pack of 4\nAmount: Rs 499\n\nCANCELLED\nOrder ID: OD1234567891\n\nRETURN\nOrder ID: OD1234567892\n\nSHIPPED\nOrder ID: OD1234567893\n\nDELIVERED\nOrder ID: OD1234567894\n\nDAILY SUMMARY - 29 Nov 2026\nNew: 3 / Cancelled: 1 / Returns: 1 / Shipped: 2 / Delivered: 1\nTotal New Order Value: Rs 1497")
        }
        findViewById<Button>(R.id.openWhatsAppBtn).setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${numberInput.text}"))) }
    }
}
