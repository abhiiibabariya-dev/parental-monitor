package com.parentmonitor

import android.app.*
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.Cursor
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

class SyncService : Service(), LocationListener {

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: android.content.SharedPreferences
    private var lastCallSync = 0L
    private var lastSmsSync = 0L
    private var lastLocation: Location? = null
    private var locationManager: LocationManager? = null

    companion object {
        // Sync every 15 seconds for near real-time
        private const val SYNC_INTERVAL_MS = 15000L
        // Location updates every 10 seconds / 5 meters
        private const val LOCATION_INTERVAL_MS = 10000L
        private const val LOCATION_DISTANCE_M = 5f
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("parent_monitor", MODE_PRIVATE)
        lastCallSync = prefs.getLong("last_call_sync", System.currentTimeMillis() - 86400000)
        lastSmsSync = prefs.getLong("last_sms_sync", System.currentTimeMillis() - 86400000)
        try {
            startForegroundNotification()
            startLocationUpdates()
        } catch (e: Exception) {
            e.printStackTrace()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scheduleSync()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        try {
            locationManager?.removeUpdates(this)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onLocationChanged(location: Location) {
        lastLocation = location
        // Send location immediately on change
        executor.execute {
            try { syncLocation() } catch (e: Exception) { e.printStackTrace() }
        }
    }

    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        try {
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, LOCATION_INTERVAL_MS, LOCATION_DISTANCE_M, this, Looper.getMainLooper())
            locationManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, LOCATION_INTERVAL_MS, LOCATION_DISTANCE_M, this, Looper.getMainLooper())
            lastLocation = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun startForegroundNotification() {
        val channelId = "parent_monitor_sync"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Family Safety", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Background sync service"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Family Safety")
            .setContentText("Keeping your family safe")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(1, notification)
        }
    }

    private fun scheduleSync() {
        // First sync immediately
        executor.execute { performSync() }
        // Then sync every 15 seconds
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (prefs.getBoolean("monitoring_active", false)) {
                    executor.execute { performSync() }
                    handler.postDelayed(this, SYNC_INTERVAL_MS)
                }
            }
        }, SYNC_INTERVAL_MS)
    }

    private fun performSync() {
        try { syncCallLogs() } catch (e: Exception) { e.printStackTrace() }
        try { syncSmsLogs() } catch (e: Exception) { e.printStackTrace() }
        try { syncNotifications() } catch (e: Exception) { e.printStackTrace() }
        try { syncLocation() } catch (e: Exception) { e.printStackTrace() }
        try { syncScreenTime() } catch (e: Exception) { e.printStackTrace() }
        try { syncContactStats() } catch (e: Exception) { e.printStackTrace() }
        try { syncBrowsingHistory() } catch (e: Exception) { e.printStackTrace() }
    }

    private fun syncCallLogs() {
        val calls = JSONArray()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

        try {
            val cursor: Cursor? = contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DURATION,
                    CallLog.Calls.DATE
                ),
                "${CallLog.Calls.DATE} > ?",
                arrayOf(lastCallSync.toString()),
                "${CallLog.Calls.DATE} ASC"
            )

            cursor?.use {
                while (it.moveToNext()) {
                    val number = it.getString(0) ?: ""
                    val name = it.getString(1) ?: getContactName(number)
                    val type = when (it.getInt(2)) {
                        CallLog.Calls.INCOMING_TYPE -> "incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                        else -> "missed"
                    }
                    val duration = it.getLong(3)
                    val date = it.getLong(4)

                    calls.put(JSONObject().apply {
                        put("phone_number", number)
                        put("contact_name", name)
                        put("call_type", type)
                        put("duration", duration)
                        put("timestamp", dateFormat.format(Date(date)))
                    })

                    lastCallSync = maxOf(lastCallSync, date)
                }
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
            return
        }

        if (calls.length() > 0) {
            val body = JSONObject().apply { put("calls", calls) }
            if (sendToServer("/api/sync/calls", body)) {
                prefs.edit().putLong("last_call_sync", lastCallSync).apply()
            }
        }
    }

    private fun syncSmsLogs() {
        val messages = JSONArray()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

        try {
            fetchSms(Telephony.Sms.Inbox.CONTENT_URI, "incoming", messages, dateFormat)
            fetchSms(Telephony.Sms.Sent.CONTENT_URI, "outgoing", messages, dateFormat)
        } catch (e: SecurityException) {
            e.printStackTrace()
            return
        }

        if (messages.length() > 0) {
            val body = JSONObject().apply { put("messages", messages) }
            if (sendToServer("/api/sync/sms", body)) {
                prefs.edit().putLong("last_sms_sync", lastSmsSync).apply()
            }
        }
    }

    private fun fetchSms(uri: Uri, type: String, messages: JSONArray, dateFormat: SimpleDateFormat) {
        val cursor = contentResolver.query(
            uri,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ?",
            arrayOf(lastSmsSync.toString()),
            "${Telephony.Sms.DATE} ASC"
        )

        cursor?.use {
            while (it.moveToNext()) {
                val number = it.getString(0) ?: ""
                val body = it.getString(1) ?: ""
                val date = it.getLong(2)

                messages.put(JSONObject().apply {
                    put("phone_number", number)
                    put("contact_name", getContactName(number))
                    put("message_type", type)
                    put("body", body)
                    put("timestamp", dateFormat.format(Date(date)))
                })

                lastSmsSync = maxOf(lastSmsSync, date)
            }
        }
    }

    private fun syncNotifications() {
        val file = File(filesDir, "pending_notifications.json")
        if (!file.exists()) return

        try {
            val content = file.readText()
            if (content.isEmpty() || content == "[]") return

            val notifications = JSONArray(content)
            if (notifications.length() == 0) return

            val body = JSONObject().apply { put("notifications", notifications) }
            if (sendToServer("/api/sync/notifications", body)) {
                file.writeText("[]")
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun syncLocation() {
        val loc = lastLocation ?: return
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

        val body = JSONObject().apply {
            put("latitude", loc.latitude)
            put("longitude", loc.longitude)
            put("accuracy", loc.accuracy)
            put("timestamp", dateFormat.format(Date(loc.time)))
        }
        sendToServer("/api/sync/location", body)
    }

    private fun syncScreenTime() {
        // Check if we have usage stats permission
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                packageName
            )
        }
        if (mode != AppOpsManager.MODE_ALLOWED) return

        val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = cal.timeInMillis
        val now = System.currentTimeMillis()

        val stats = usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, now)
        if (stats.isNullOrEmpty()) return

        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val apps = JSONArray()
        for (stat in stats) {
            if (stat.totalTimeInForeground <= 0) continue
            val appName = try {
                val appInfo = packageManager.getApplicationInfo(stat.packageName, 0)
                packageManager.getApplicationLabel(appInfo).toString()
            } catch (e: Exception) {
                stat.packageName
            }
            apps.put(JSONObject().apply {
                put("app_name", appName)
                put("app_package", stat.packageName)
                put("usage_minutes", stat.totalTimeInForeground / 60000)
                put("date", todayStr)
            })
        }

        if (apps.length() > 0) {
            val body = JSONObject().apply { put("apps", apps) }
            sendToServer("/api/sync/screentime", body)
        }
    }

    private fun syncContactStats() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        // Map of phone_number -> {call_count, sms_count, last_contact}
        val contactMap = mutableMapOf<String, Triple<Int, Int, Long>>()

        // Count calls per number
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            try {
                val callCursor = contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                    null, null, null
                )
                callCursor?.use {
                    while (it.moveToNext()) {
                        val number = it.getString(0) ?: continue
                        val date = it.getLong(1)
                        val existing = contactMap[number]
                        contactMap[number] = Triple(
                            (existing?.first ?: 0) + 1,
                            existing?.second ?: 0,
                            maxOf(existing?.third ?: 0L, date)
                        )
                    }
                }
            } catch (e: SecurityException) {
                e.printStackTrace()
            }
        }

        // Count SMS per number
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                for (uri in listOf(Telephony.Sms.Inbox.CONTENT_URI, Telephony.Sms.Sent.CONTENT_URI)) {
                    val smsCursor = contentResolver.query(
                        uri,
                        arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE),
                        null, null, null
                    )
                    smsCursor?.use {
                        while (it.moveToNext()) {
                            val number = it.getString(0) ?: continue
                            val date = it.getLong(1)
                            val existing = contactMap[number]
                            contactMap[number] = Triple(
                                existing?.first ?: 0,
                                (existing?.second ?: 0) + 1,
                                maxOf(existing?.third ?: 0L, date)
                            )
                        }
                    }
                }
            } catch (e: SecurityException) {
                e.printStackTrace()
            }
        }

        if (contactMap.isEmpty()) return

        val contacts = JSONArray()
        for ((number, stats) in contactMap) {
            val name = getContactName(number)
            contacts.put(JSONObject().apply {
                put("contact_name", name.ifEmpty { number })
                put("phone_number", number)
                put("call_count", stats.first)
                put("sms_count", stats.second)
                put("last_contact", dateFormat.format(Date(stats.third)))
            })
        }

        val body = JSONObject().apply { put("contacts", contacts) }
        sendToServer("/api/sync/contacts", body)
    }

    private fun syncBrowsingHistory() {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        val history = JSONArray()

        // Try Chrome content provider
        try {
            val chromeCursor = contentResolver.query(
                Uri.parse("content://com.android.chrome.browser/bookmarks"),
                arrayOf("url", "title", "created"),
                null, null, null
            )
            chromeCursor?.use {
                while (it.moveToNext()) {
                    val url = it.getString(0) ?: continue
                    val titleVal = it.getString(1) ?: ""
                    val timestamp = try { it.getLong(2) } catch (e: Exception) { System.currentTimeMillis() }
                    history.put(JSONObject().apply {
                        put("url", url)
                        put("title", titleVal)
                        put("browser", "Chrome")
                        put("timestamp", dateFormat.format(Date(timestamp)))
                    })
                }
            }
        } catch (e: SecurityException) {
            // Chrome browser access is restricted
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Try default browser content provider
        try {
            val browserCursor = contentResolver.query(
                Uri.parse("content://browser/bookmarks"),
                arrayOf("url", "title", "created"),
                null, null, null
            )
            browserCursor?.use {
                while (it.moveToNext()) {
                    val url = it.getString(0) ?: continue
                    val titleVal = it.getString(1) ?: ""
                    val timestamp = try { it.getLong(2) } catch (e: Exception) { System.currentTimeMillis() }
                    history.put(JSONObject().apply {
                        put("url", url)
                        put("title", titleVal)
                        put("browser", "Default")
                        put("timestamp", dateFormat.format(Date(timestamp)))
                    })
                }
            }
        } catch (e: SecurityException) {
            // Default browser access is restricted
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (history.length() > 0) {
            val body = JSONObject().apply { put("history", history) }
            sendToServer("/api/sync/browsing", body)
        }
    }

    private fun sendToServer(path: String, body: JSONObject): Boolean {
        val serverUrl = prefs.getString("server_url", "") ?: return false
        val apiKey = prefs.getString("api_key", "") ?: return false
        if (serverUrl.isEmpty() || apiKey.isEmpty()) return false

        return try {
            val url = URL("$serverUrl$path")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("X-API-Key", apiKey)
            conn.setRequestProperty("Bypass-Tunnel-Reminder", "true")
            conn.doOutput = true
            conn.connectTimeout = 10000
            conn.readTimeout = 10000

            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }

            val responseCode = conn.responseCode
            conn.disconnect()
            responseCode == 200
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun getContactName(phoneNumber: String): String {
        if (phoneNumber.isEmpty()) return ""
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else ""
            } ?: ""
        } catch (e: Exception) { "" }
    }
}
