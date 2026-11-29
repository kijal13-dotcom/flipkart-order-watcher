package com.askenterprises.orderwatcher

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.*
import kotlin.coroutines.resume

class OrderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    private val ORDER_JS = """
        (function(){
            var orders = [];
            var seen = {};
            var rows = document.querySelectorAll("table tbody tr, [class*='order'], [class*='Order'], [class*='card'], [class*='return'], [class*='Return'], [class*='shipment'], [class*='Shipment']");
            rows.forEach(function(row){
                var t = row.innerText || "";
                var m = t.match(/OD\d{10,}/);
                if(!m) return;
                if((t.match(/OD\d{10,}/g)||[]).length > 1) return;
                if(seen[m[0]]) return;
                seen[m[0]] = true;
                var amt = t.match(/₹\s?[\d,]+\.?\d*/);
                var pin = t.match(/\b\d{6}\b/);
                var dt = t.match(/\d{2}[-/]\d{2}[-/]\d{2,4}/);
                var status = "New";
                var lower = t.toLowerCase();
                if(lower.indexOf("cancel")>=0) status = "Cancelled";
                else if(lower.indexOf("return")>=0 || lower.indexOf("rto")>=0) status = "Return";
                else if(lower.indexOf("delivered")>=0) status = "Delivered";
                else if(lower.indexOf("out for delivery")>=0) status = "Out for Delivery";
                else if(lower.indexOf("shipped")>=0 || lower.indexOf("in transit")>=0 || lower.indexOf("dispatched")>=0) status = "Shipped";
                else if(lower.indexOf("ready to ship")>=0) status = "Ready to Ship";
                else if(lower.indexOf("packed")>=0) status = "Packed";
                orders.push({orderId: m[0], product: (row.innerText||"").split("\n").filter(function(x){return x.length>5 && x.length<140 && x.indexOf("OD")<0})[0]||"", amount: amt ? amt[0] : "", amountNum: amt ? parseFloat(amt[0].replace(/[^0-9.]/g,"")) : 0, pincode: pin ? pin[0] : "", orderDate: dt ? dt[0] : "", status: status, raw: t.slice(0,400)});
            });
            return JSON.stringify(orders);
        })()
    """.trimIndent()

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("watcher", Context.MODE_PRIVATE)
        val number = prefs.getString("whatsappNumber", "") ?: ""
        if (number.isEmpty()) return Result.success()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        // Reset daily counters if new day
        if (prefs.getString("summaryDate", "") != today) {
            prefs.edit().putString("summaryDate", today).putInt("todayNew", 0).putInt("todayCancelled", 0).putInt("todayReturn", 0).putInt("todayShipped", 0).putInt("todayDelivered", 0).putFloat("todayValue", 0f).putBoolean("summarySentToday", false).apply()
        }
        val ordersJson = loadOrdersInWebView()
        if (ordersJson.isNullOrEmpty()) {
            maybeSendSummary(prefs, number, today)
            return Result.retry()
        }
        val orders = JSONArray(ordersJson)
        val seenNew = prefs.getStringSet("seenOrderIds", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        val seenCancelled = prefs.getStringSet("seenCancelledIds", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        val seenReturn = prefs.getStringSet("seenReturnIds", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        val seenShipped = prefs.getStringSet("seenShippedIds", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        val seenDelivered = prefs.getStringSet("seenDeliveredIds", mutableSetOf())?.toMutableSet() ?: mutableSetOf()

        var cNew = prefs.getInt("todayNew", 0); var cCan = prefs.getInt("todayCancelled", 0)
        var cRet = prefs.getInt("todayReturn", 0); var cShip = prefs.getInt("todayShipped", 0)
        var cDel = prefs.getInt("todayDelivered", 0); var cVal = prefs.getFloat("todayValue", 0f)

        val alertNew = prefs.getBoolean("alertNew", true)
        val alertCan = prefs.getBoolean("alertCancelled", true)
        val alertRet = prefs.getBoolean("alertReturn", true)
        val alertShip = prefs.getBoolean("alertShipped", true)
        val alertDel = prefs.getBoolean("alertDelivered", true)

        for (i in 0 until orders.length()) {
            val obj = orders.getJSONObject(i)
            val id = obj.optString("orderId"); val status = obj.optString("status", "New")
            if (id.isEmpty()) continue
            val amtNum = obj.optDouble("amountNum", 0.0).toFloat()
            // NEW
            if (!seenNew.contains(id) && !seenCancelled.contains(id) && !seenReturn.contains(id) && !seenShipped.contains(id) && !seenDelivered.contains(id)) {
                seenNew.add(id); cNew++; cVal += amtNum
                if (alertNew) {
                    val msg = "NEW FLIPKART ORDER\n\nOrder ID: $id\nProduct: ${obj.optString("product")}\nAmount: ${obj.optString("amount")}\nPincode: ${obj.optString("pincode")}\nOrder Date: ${obj.optString("orderDate")}\nStatus: $status\n\nCheck Seller Hub: https://seller.flipkart.com/dashboard"
                    WhatsAppSender.send(applicationContext, number, msg)
                    OrderStore.addNotification(applicationContext, "New Flipkart Order: $id", obj.optString("product"))
                }
                continue
            }
            // CANCELLED
            if (status == "Cancelled" && !seenCancelled.contains(id)) {
                seenCancelled.add(id); cCan++
                if (alertCan) {
                    val msg = "CANCELLED - FLIPKART ORDER\n\nOrder ID: $id\nProduct: ${obj.optString("product")}\nAmount: ${obj.optString("amount")}\nPincode: ${obj.optString("pincode")}\nStatus: Cancelled\n\nCheck Seller Hub > Cancellations"
                    WhatsAppSender.send(applicationContext, number, msg)
                    OrderStore.addNotification(applicationContext, "Cancelled Order: $id", obj.optString("product"))
                }
                continue
            }
            // RETURN
            if (status == "Return" && !seenReturn.contains(id)) {
                seenReturn.add(id); cRet++
                if (alertRet) {
                    val msg = "RETURN / RETURN REQUESTED - FLIPKART ORDER\n\nOrder ID: $id\nProduct: ${obj.optString("product")}\nAmount: ${obj.optString("amount")}\nPincode: ${obj.optString("pincode")}\nStatus: Return Requested / Returned\n\nCheck Seller Hub > Returns - Approve / Arrange Pickup"
                    WhatsAppSender.send(applicationContext, number, msg)
                    OrderStore.addNotification(applicationContext, "Return Requested: $id", obj.optString("product"))
                }
                continue
            }
            // SHIPPED
            if ((status == "Shipped" || status == "Out for Delivery") && !seenShipped.contains(id)) {
                seenShipped.add(id); cShip++
                if (alertShip) {
                    val msg = "SHIPPED - FLIPKART ORDER\n\nOrder ID: $id\nProduct: ${obj.optString("product")}\nAmount: ${obj.optString("amount")}\nPincode: ${obj.optString("pincode")}\nStatus: $status\n\nTracking: Check Seller Hub > Shipments"
                    WhatsAppSender.send(applicationContext, number, msg)
                    OrderStore.addNotification(applicationContext, "Shipped: $id", obj.optString("product"))
                }
                continue
            }
            // DELIVERED
            if (status == "Delivered" && !seenDelivered.contains(id)) {
                seenDelivered.add(id); cDel++
                if (alertDel) {
                    val msg = "DELIVERED - FLIPKART ORDER\n\nOrder ID: $id\nProduct: ${obj.optString("product")}\nAmount: ${obj.optString("amount")}\nPincode: ${obj.optString("pincode")}\nStatus: Delivered\n\nPayment will settle as per Flipkart cycle."
                    WhatsAppSender.send(applicationContext, number, msg)
                    OrderStore.addNotification(applicationContext, "Delivered: $id", obj.optString("product"))
                }
                continue
            }
        }
        prefs.edit().putStringSet("seenOrderIds", seenNew).putStringSet("seenCancelledIds", seenCancelled).putStringSet("seenReturnIds", seenReturn).putStringSet("seenShippedIds", seenShipped).putStringSet("seenDeliveredIds", seenDelivered).putInt("todayNew", cNew).putInt("todayCancelled", cCan).putInt("todayReturn", cRet).putInt("todayShipped", cShip).putInt("todayDelivered", cDel).putFloat("todayValue", cVal).putLong("lastCheck", System.currentTimeMillis()).apply()
        maybeSendSummary(prefs, number, today)
        return Result.success()
    }

    private fun maybeSendSummary(prefs: android.content.SharedPreferences, number: String, today: String) {
        if (!prefs.getBoolean("alertSummary", true)) return
        if (prefs.getBoolean("summarySentToday", false)) return
        val summaryTime = prefs.getString("summaryTime", "21:00") ?: "21:00"
        val parts = summaryTime.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 21
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val now = Calendar.getInstance()
        if (now.get(Calendar.HOUR_OF_DAY) < h || (now.get(Calendar.HOUR_OF_DAY) == h && now.get(Calendar.MINUTE) < m)) return
        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
        val cNew = prefs.getInt("todayNew", 0); val cCan = prefs.getInt("todayCancelled", 0)
        val cRet = prefs.getInt("todayReturn", 0); val cShip = prefs.getInt("todayShipped", 0)
        val cDel = prefs.getInt("todayDelivered", 0); val cVal = prefs.getFloat("todayValue", 0f)
        val msg = "DAILY SUMMARY - FLIPKART - $dateStr\n\n" +
            "New Orders: $cNew\n" +
            "Cancelled: $cCan\n" +
            "Returns: $cRet\n" +
            "Shipped: $cShip\n" +
            "Delivered: $cDel\n" +
            "Total New Order Value: Rs ${String.format("%.0f", cVal)}\n\n" +
            "Net New (New - Cancelled): ${cNew - cCan}\n" +
            "Check Seller Hub: https://seller.flipkart.com/dashboard"
        WhatsAppSender.send(applicationContext, number, msg)
        prefs.edit().putBoolean("summarySentToday", true).apply()
    }

    private suspend fun loadOrdersInWebView(): String? = suspendCancellableCoroutine { cont ->
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                val webView = WebView(applicationContext)
                webView.settings.javaScriptEnabled = true
                webView.settings.domStorageEnabled = true
                webView.settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
                CookieManager.getInstance().setAcceptCookie(true)
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.postDelayed({
                            view.evaluateJavascript(ORDER_JS) { result ->
                                val clean = result?.trim('"')?.replace("\\\"", "\"")?.replace("\\\\", "\\")
                                cont.resume(clean)
                            }
                        }, 8000)
                    }
                }
                webView.loadUrl("https://seller.flipkart.com/dashboard")
            } catch (e: Exception) { cont.resume(null) }
        }
    }
}
