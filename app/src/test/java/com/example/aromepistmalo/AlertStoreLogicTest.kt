package com.example.aromepistmalo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class AlertStoreLogicTest {

    private fun w(day: Int, hour: Int) =
        AlertWindow(LocalDateTime.of(2026, 12, day, hour, 0), LocalDateTime.of(2026, 12, day, hour + 3, 0), 18, 20, null, 6)

    @Test
    fun dejaNotifieFiltre() {
        val ws = listOf(w(19, 12), w(20, 9))
        val notified = setOf(AlertDedup.key("a1", w(19, 12)))
        assertEquals(listOf(w(20, 9)), AlertDedup.fresh("a1", ws, notified))
    }

    @Test
    fun nouveauCreneauGarde() {
        val ws = listOf(w(19, 12))
        // même créneau, autre alerte : notifié quand même
        val notified = setOf(AlertDedup.key("a2", w(19, 12)))
        assertEquals(ws, AlertDedup.fresh("a1", ws, notified))
    }

    @Test
    fun creneauDecaleNonRenotifie() {
        val notified = setOf(AlertDedup.key("a1", w(19, 12)))       // 12h-15h déjà notifié
        val decale = w(19, 13)                                        // 13h-16h : même épisode
        val apres = w(19, 15)                                         // 15h-18h : ne chevauche pas
        assertEquals(listOf(apres), AlertDedup.fresh("a1", listOf(decale, apres), notified))
    }

    @Test
    fun rienMarqueSiNotificationsBloquees() {
        val found = listOf("a1" to w(19, 12), "a1" to w(20, 9))
        val (show, kept) = AlertDedup.select(found, emptySet(), canNotify = false)
        assertEquals(emptyList<Pair<String, AlertWindow>>(), show)
        assertEquals(emptySet<String>(), kept)
    }

    @Test
    fun selectionMarqueCeQuiEstAffiche() {
        val found = listOf("a1" to w(19, 12), "a1" to w(19, 13), "a1" to w(20, 9))
        val (show, kept) = AlertDedup.select(found, emptySet(), canNotify = true)
        // 13h chevauche 12h-15h, retenu dans la même passe : pas de doublon
        assertEquals(listOf("a1" to w(19, 12), "a1" to w(20, 9)), show)
        assertEquals(setOf(AlertDedup.key("a1", w(19, 12)), AlertDedup.key("a1", w(20, 9))), kept)
    }

    @Test
    fun purgeAnciennesCles() {
        val old = AlertDedup.key("a1", w(15, 9))
        val recent = AlertDedup.key("a1", w(19, 12))
        val now = LocalDateTime.of(2026, 12, 18, 10, 0)
        assertEquals(setOf(recent), AlertDedup.purge(setOf(old, recent, "a1@n'importe quoi"), now))
    }

    // --- Rappel ---

    private val now = LocalDateTime.of(2026, 12, 19, 10, 0)
    private val sillon = WindAlert(id = "a1", spotName = "Sillon", lat = 48.66, lon = -2.03)

    private fun r(id: String, startH: Int, endH: Int, day: Int = 19) =
        AlertReminder(id, LocalDateTime.of(2026, 12, day, startH, 0).toString(), LocalDateTime.of(2026, 12, day, endH, 0).toString(), "$id $startH")

    @Test
    fun rappelLePlusProche() {
        val list = listOf(r("a1", 14, 18, 20), r("a1", 12, 18))
        assertEquals(r("a1", 12, 18), Reminders.current(list, listOf(sillon), 48.66, -2.03, now))
    }

    @Test
    fun rappelEnCoursGarde() {
        assertEquals(r("a1", 8, 12), Reminders.current(listOf(r("a1", 8, 12)), listOf(sillon), 48.66, -2.03, now))
    }

    @Test
    fun rappelPasseIgnore() {
        assertEquals(null, Reminders.current(listOf(r("a1", 6, 10)), listOf(sillon), 48.66, -2.03, now))
    }

    @Test
    fun rappelAlerteDesactiveeOuSupprimee() {
        val list = listOf(r("a1", 12, 18))
        assertEquals(null, Reminders.current(list, listOf(sillon.copy(enabled = false)), 48.66, -2.03, now))
        assertEquals(null, Reminders.current(list, emptyList(), 48.66, -2.03, now))
    }

    @Test
    fun rappelAutreSpot() {
        val list = listOf(r("a1", 12, 18))
        assertEquals(null, Reminders.current(list, listOf(sillon), 48.70, -2.03, now))
        assertEquals(r("a1", 12, 18), Reminders.current(list, listOf(sillon), 48.66004, -2.03, now))
    }

    @Test
    fun ajoutEtPurgeRappels() {
        val list = Reminders.add(listOf(r("a1", 12, 18)), r("a1", 12, 18))
        assertEquals(1, list.size)
        val purged = Reminders.purge(listOf(r("a1", 6, 9), r("a1", 12, 18)), now)
        assertEquals(listOf(r("a1", 12, 18)), purged)
    }
}
