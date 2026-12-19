package com.example.aromepistmalo

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

object AlertScheduler {
    const val CHANNEL_ID = "alertes_vent"
    private const val WORK_NAME = "alertes_vent"
    private const val WORK_NOW = "alertes_vent_maintenant"

    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Planifie la vérification toutes les 3 h (sans la relancer si elle existe déjà). */
    fun ensure(ctx: Context) {
        createChannel(ctx)
        val req = PeriodicWorkRequestBuilder<AlertWorker>(3, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Vérification immédiate ; signale aussi quand rien n'est trouvé. */
    fun runNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<AlertWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(AlertWorker.KEY_FORCE to true))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, req)
    }

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Alertes vent", NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = "Créneaux de vent correspondant à vos alertes"
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    /** Permission accordée, notifications de l'appli actives et canal « Alertes vent » non coupé. */
    fun canNotify(ctx: Context): Boolean {
        val permission = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!permission || !NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
            if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        return true
    }

    /** L'appli est-elle exemptée de l'optimisation batterie (« Non restreinte ») ? */
    fun batteryUnrestricted(ctx: Context): Boolean =
        ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
}

class AlertWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    companion object {
        const val KEY_FORCE = "force"
        const val EXTRA_ALERT = "alerte_id"
        const val EXTRA_LAT = "alerte_lat"
        const val EXTRA_LON = "alerte_lon"
        const val EXTRA_SPOT = "alerte_spot"
        const val EXTRA_START = "alerte_debut"
        const val EXTRA_END = "alerte_fin"
        private val PARIS: ZoneId = ZoneId.of("Europe/Paris")
    }

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val store = AlertStore(ctx)
        val alerts = store.load().filter { it.enabled }
        val force = inputData.getBoolean(KEY_FORCE, false)
        if (alerts.isEmpty()) {
            if (force) notify(ctx, "test".hashCode(), "Alertes vent", "Aucune alerte active.")
            return Result.success()
        }

        val now = LocalDateTime.now(PARIS)
        val today = LocalDate.now(PARIS)
        val found = ArrayList<Pair<WindAlert, AlertWindow>>()
        try {
            for ((coords, group) in alerts.groupBy { it.lat to it.lon }) {
                val hours = fetchAlertHours(coords.first, coords.second)
                for (a in group) {
                    AlertChecker.findWindows(a, hours, today)
                        .filter { it.endExclusive.isAfter(now) }
                        .forEach { found.add(a to it) }
                }
            }
        } catch (e: Exception) {
            if (force) notify(ctx, "test".hashCode(), "Alertes vent", "Prévisions indisponibles : ${e.message}")
            return if (runAttemptCount < 3) Result.retry() else Result.failure()
        }

        val byId = alerts.associateBy { it.id }
        val allowed = AlertScheduler.canNotify(ctx)
        val (show, keys) = AlertDedup.select(found.map { it.first.id to it.second }, store.notified(), allowed)
        var reminders = store.reminders()
        for ((id, w) in show) {
            val a = byId.getValue(id)
            val title = a.text.ifBlank { AlertChecker.defaultText(a) }
            val text = AlertChecker.notificationText(a, w)
            val key = AlertDedup.key(id, w)
            val open = Intent(ctx, MainActivity::class.java)
                .putExtra(EXTRA_ALERT, id)
                .putExtra(EXTRA_LAT, a.lat)
                .putExtra(EXTRA_LON, a.lon)
                .putExtra(EXTRA_SPOT, a.spotName)
                .putExtra(EXTRA_START, w.start.toString())
                .putExtra(EXTRA_END, w.endExclusive.toString())
            notify(ctx, key.hashCode(), title, text, open)
            reminders = Reminders.add(reminders, AlertReminder(id, w.start.toString(), w.endExclusive.toString(), text))
        }
        val sent = show.size
        store.saveNotified(AlertDedup.purge(keys, now))
        store.saveReminders(Reminders.purge(reminders, now))

        if (force && sent == 0) {
            val msg = if (found.isEmpty()) "Aucun créneau trouvé pour ${alerts.size} alerte(s)."
                else "${found.size} créneau(x) trouvé(s), déjà notifié(s)."
            notify(ctx, "test".hashCode(), "Alertes vent", msg)
        }
        return Result.success()
    }

    private fun notify(ctx: Context, id: Int, title: String, text: String, target: Intent? = null) {
        if (!AlertScheduler.canNotify(ctx)) return
        AlertScheduler.createChannel(ctx)
        val intent = (target ?: Intent(ctx, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        // Un PendingIntent par créneau (requestCode = id) : sinon les extras de la dernière notification écrasent les autres.
        val open = PendingIntent.getActivity(
            ctx, id, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, AlertScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sillon_icon)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}

/** Prévision des alertes (AROME puis ARPEGE, heure par heure, 4 jours), partagée avec la barre du tableau. */
suspend fun fetchAlertHours(lat: Double, lon: Double): List<HourPoint> {
    val h = MeteoClient.api.getAlertForecast(lat, lon).hourly ?: error("réponse vide")
    val times = h.time ?: error("réponse vide")
    val out = ArrayList<HourPoint>(times.size)
    for (i in times.indices) {
        val speed = h.windSpeed10m?.getOrNull(i) ?: continue
        val dir = h.windDirection10m?.getOrNull(i) ?: continue
        val t = runCatching { LocalDateTime.parse(times[i]) }.getOrNull() ?: continue
        out.add(HourPoint(t, speed, h.windGusts10m?.getOrNull(i), dir.roundToInt()))
    }
    return out
}
