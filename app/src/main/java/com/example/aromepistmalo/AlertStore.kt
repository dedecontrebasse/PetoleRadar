package com.example.aromepistmalo

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.LocalDateTime

/** Alertes et créneaux déjà notifiés, enregistrés sur le téléphone. */
class AlertStore(context: Context) {

    private val prefs = context.getSharedPreferences("alertes_v1", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load(): MutableList<WindAlert> {
        val json = prefs.getString("alerts", null) ?: return mutableListOf()
        return try {
            val type = object : TypeToken<List<WindAlert>>() {}.type
            gson.fromJson<List<WindAlert>>(json, type)?.toMutableList() ?: mutableListOf()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun save(list: List<WindAlert>) {
        prefs.edit().putString("alerts", gson.toJson(list)).apply()
    }

    fun notified(): Set<String> = prefs.getStringSet("notified", emptySet())?.toSet() ?: emptySet()

    fun saveNotified(keys: Set<String>) {
        prefs.edit().putStringSet("notified", keys).apply()
    }

    fun reminders(): List<AlertReminder> {
        val json = prefs.getString("reminders", null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<AlertReminder>>() {}.type
            gson.fromJson<List<AlertReminder>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveReminders(list: List<AlertReminder>) {
        prefs.edit().putString("reminders", gson.toJson(list)).apply()
    }
}

/** Créneau notifié, rappelé sous l'en-tête du spot tant qu'il n'est pas passé. Dates ISO. */
data class AlertReminder(val alertId: String, val start: String, val end: String, val text: String)

object Reminders {

    private fun end(r: AlertReminder): LocalDateTime? = runCatching { LocalDateTime.parse(r.end) }.getOrNull()
    private fun start(r: AlertReminder): LocalDateTime? = runCatching { LocalDateTime.parse(r.start) }.getOrNull()

    fun add(list: List<AlertReminder>, r: AlertReminder): List<AlertReminder> =
        list.filterNot { it.alertId == r.alertId && it.start == r.start && it.end == r.end } + r

    fun purge(list: List<AlertReminder>, now: LocalDateTime): List<AlertReminder> =
        list.filter { end(it)?.isAfter(now) == true }

    /** Le prochain créneau (ou celui en cours) d'une alerte active de ce spot. */
    fun current(list: List<AlertReminder>, alerts: List<WindAlert>, lat: Double, lon: Double, now: LocalDateTime): AlertReminder? {
        val ids = alerts.filter {
            it.enabled && kotlin.math.abs(it.lat - lat) < 1e-4 && kotlin.math.abs(it.lon - lon) < 1e-4
        }.map { it.id }.toSet()
        return purge(list, now).filter { it.alertId in ids }.minByOrNull { start(it) ?: LocalDateTime.MAX }
    }
}

/**
 * Anti-doublon : clé "alerte@début@fin". Un créneau qui chevauche un créneau
 * déjà notifié pour la même alerte (prévision légèrement décalée) n'est pas renotifié.
 */
object AlertDedup {

    fun key(alertId: String, w: AlertWindow): String = "$alertId@${w.start}@${w.endExclusive}"

    private fun parse(k: String): Triple<String, LocalDateTime, LocalDateTime>? {
        val parts = k.split('@')
        if (parts.size != 3) return null
        val s = runCatching { LocalDateTime.parse(parts[1]) }.getOrNull() ?: return null
        val e = runCatching { LocalDateTime.parse(parts[2]) }.getOrNull() ?: return null
        return Triple(parts[0], s, e)
    }

    fun fresh(alertId: String, ws: List<AlertWindow>, notified: Set<String>): List<AlertWindow> {
        val done = notified.mapNotNull { parse(it) }.filter { it.first == alertId }
        return ws.filter { w -> done.none { (_, s, e) -> w.start.isBefore(e) && s.isBefore(w.endExclusive) } }
    }

    /**
     * Créneaux à notifier et clés à mémoriser. Si l'appli ne peut pas notifier,
     * rien n'est mémorisé : les créneaux seront signalés une fois les notifications autorisées.
     */
    fun select(
        found: List<Pair<String, AlertWindow>>,
        notified: Set<String>,
        canNotify: Boolean
    ): Pair<List<Pair<String, AlertWindow>>, Set<String>> {
        if (!canNotify) return emptyList<Pair<String, AlertWindow>>() to notified
        val keys = notified.toMutableSet()
        val show = ArrayList<Pair<String, AlertWindow>>()
        for ((id, w) in found) {
            if (fresh(id, listOf(w), keys).isEmpty()) continue
            show.add(id to w)
            keys.add(key(id, w))
        }
        return show to keys
    }

    /** Oublie les créneaux terminés depuis plus d'un jour. */
    fun purge(notified: Set<String>, now: LocalDateTime): Set<String> {
        val limit = now.minusDays(1)
        return notified.filter { k -> parse(k)?.third?.isBefore(limit) == false }.toSet()
    }
}
