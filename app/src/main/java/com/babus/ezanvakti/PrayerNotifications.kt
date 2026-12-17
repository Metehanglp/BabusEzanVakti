package com.babus.ezanvakti

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val PRAYER_CHANNEL_ID = "ezan_vakti_prayer_times"
private const val PRAYER_PREFS = "ezan_vakti_data"

object PrayerNotificationScheduler {
    fun enable(context: Context, latitude: Double, longitude: Double) {
        context.getSharedPreferences(PRAYER_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("prayer_notifications_enabled", true)
            .putString("prayer_latitude", latitude.toString())
            .putString("prayer_longitude", longitude.toString())
            .apply()
        schedule(context, latitude, longitude)
    }

    fun disable(context: Context) {
        context.getSharedPreferences(PRAYER_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("prayer_notifications_enabled", false).apply()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (dayOffset in 0..10) {
            val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, dayOffset) }
            for (index in 0..4) {
                val pending = pendingIntent(context, calendar.time, index, "", create = false)
                if (pending != null) alarmManager.cancel(pending)
            }
        }
    }

    fun schedule(context: Context, latitude: Double, longitude: Double) {
        val prefs = context.getSharedPreferences(PRAYER_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("prayer_notifications_enabled", false)) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val params = CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters.apply {
            fajrAngle = 18.0
            ishaAngle = 17.0
            madhab = Madhab.HANAFI
        }
        val now = System.currentTimeMillis()
        for (dayOffset in 0..7) {
            val calendar = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.DAY_OF_YEAR, dayOffset)
            }
            val times = PrayerTimes(
                Coordinates(latitude, longitude),
                DateComponents.from(calendar.time),
                params
            )
            val prayerList = listOf(
                "İmsak" to times.fajr,
                "Öğle" to times.dhuhr,
                "İkindi" to times.asr,
                "Akşam" to times.maghrib,
                "Yatsı" to times.isha
            )
            prayerList.forEachIndexed { index, item ->
                val triggerAt = item.second.time
                if (triggerAt > now + 5_000L) {
                    val intent = Intent(context, PrayerAlarmReceiver::class.java).apply {
                        putExtra("prayer_name", item.first)
                        putExtra("notification_id", requestCode(calendar.time, index))
                    }
                    val pending = PendingIntent.getBroadcast(
                        context,
                        requestCode(calendar.time, index),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                        } else {
                            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                        }
                    } catch (_: SecurityException) {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                    }
                }
            }
        }
    }

    private fun requestCode(date: Date, index: Int): Int {
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(date).toInt()
        return day * 10 + index
    }

    private fun pendingIntent(context: Context, date: Date, index: Int, name: String, create: Boolean): PendingIntent? {
        val intent = Intent(context, PrayerAlarmReceiver::class.java).apply { putExtra("prayer_name", name) }
        val flags = if (create) PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            else PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode(date, index), intent, flags)
    }
}

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences(PRAYER_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("prayer_notifications_enabled", false)) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                PRAYER_CHANNEL_ID,
                "Namaz vakti bildirimleri",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Namaz vakitlerinde hatırlatma bildirimi"
                setSound(sound, attributes)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }

        val hasPermission = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            val prayerName = intent.getStringExtra("prayer_name") ?: "Namaz"
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, PRAYER_CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION") Notification.Builder(context)
            }
            val notification = builder
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("$prayerName vakti")
                .setContentText("Namaz vaktin girdi. Ezan Vakti uygulamasını aç.")
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_ALARM)
                .build()
            manager.notify(intent.getIntExtra("notification_id", 100), notification)
        }

        val latitude = prefs.getString("prayer_latitude", "40.3167")?.toDoubleOrNull() ?: 40.3167
        val longitude = prefs.getString("prayer_longitude", "36.5500")?.toDoubleOrNull() ?: 36.55
        PrayerNotificationScheduler.schedule(context, latitude, longitude)
    }
}

class PrayerBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences(PRAYER_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("prayer_notifications_enabled", false)) return
        val latitude = prefs.getString("prayer_latitude", "40.3167")?.toDoubleOrNull() ?: 40.3167
        val longitude = prefs.getString("prayer_longitude", "36.5500")?.toDoubleOrNull() ?: 36.55
        PrayerNotificationScheduler.schedule(context, latitude, longitude)
    }
}
