package com.askenterprises.orderwatcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

object WhatsAppSender {
    fun send(context: Context, number: String, text: String) {
        val prefs = context.getSharedPreferences("watcher", Context.MODE_PRIVATE)
        val mode = prefs.getInt("whatsappMode", 0)
        val cleanNum = number.replace(Regex("[^0-9]"), "")
        when (mode) {
            1 -> {
                val phoneId = prefs.getString("cloudPhoneId", "") ?: ""
                val token = prefs.getString("cloudToken", "") ?: ""
                if (phoneId.isEmpty() || token.isEmpty()) { openWaMe(context, cleanNum, text); return }
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val client = OkHttpClient()
                        val json = JSONObject().apply { put("messaging_product", "whatsapp"); put("to", cleanNum); put("type", "text"); put("text", JSONObject().put("body", text)) }
                        val req = Request.Builder().url("https://graph.facebook.com/v21.0/$phoneId/messages").addHeader("Authorization", "Bearer $token").addHeader("Content-Type", "application/json").post(json.toString().toRequestBody("application/json".toMediaType())).build()
                        client.newCall(req).execute().close()
                    } catch (e: Exception) { openWaMe(context, cleanNum, text) }
                }
            }
            2 -> {
                val key = prefs.getString("callmebotKey", "") ?: ""
                if (key.isEmpty()) { openWaMe(context, cleanNum, text); return }
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val client = OkHttpClient()
                        val url = "https://api.callmebot.com/whatsapp.php?phone=$cleanNum&text=${URLEncoder.encode(text, "UTF-8")}&apikey=$key"
                        client.newCall(Request.Builder().url(url).build()).execute().close()
                    } catch (e: Exception) { openWaMe(context, cleanNum, text) }
                }
            }
            else -> openWaMe(context, cleanNum, text)
        }
    }
    private fun openWaMe(context: Context, number: String, text: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=${URLEncoder.encode(text, "UTF-8")}"))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) { Toast.makeText(context, "Could not open WhatsApp", Toast.LENGTH_LONG).show() }
    }
}
