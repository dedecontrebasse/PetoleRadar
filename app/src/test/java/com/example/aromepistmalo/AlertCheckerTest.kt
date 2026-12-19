package com.example.aromepistmalo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class AlertCheckerTest {

    private val today = LocalDate.of(2026, 12, 17) // jeudi

    private fun alert(
        sectors: Set<Int> = (0..7).toSet(),
        minHours: Int = 3,
        blocks: Set<Int> = (0..7).toSet(),
        days: Set<Int> = (1..7).toSet(),
        horizonTo: Int = 4
    ) = WindAlert(
        id = "a1", spotName = "Sillon", lat = 48.66, lon = -2.03,
        minKt = 15, maxKt = 25, sectors = sectors, minHours = minHours,
        blocks = blocks, days = days, horizonFrom = 1, horizonTo = horizonTo
    )

    /** Heures consécutives à partir de [start], une valeur de vent par heure. */
    private fun hours(start: LocalDateTime, speeds: List<Double>, dir: Int = 270, gust: Double? = null) =
        speeds.mapIndexed { i, s -> HourPoint(start.plusHours(i.toLong()), s, gust, dir) }

    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 12, day, hour, 0)

    @Test
    fun creneauConformeDetecte() {
        val pts = hours(at(17, 6), listOf(10.0) + List(6) { 18.0 } + listOf(10.0), gust = 26.0)
        val ws = AlertChecker.findWindows(alert(), pts, today)
        assertEquals(1, ws.size)
        assertEquals(at(17, 7), ws[0].start)
        assertEquals(at(17, 13), ws[0].endExclusive)
        assertEquals(18, ws[0].minKt)
        assertEquals(18, ws[0].maxKt)
        assertEquals(26, ws[0].maxGustKt)
        assertEquals(6, ws[0].mainSector)
    }

    @Test
    fun tropCourtIgnore() {
        val pts = hours(at(17, 6), listOf(10.0, 18.0, 18.0, 10.0))
        assertTrue(AlertChecker.findWindows(alert(), pts, today).isEmpty())
    }

    @Test
    fun bornesInclusives() {
        val ok = hours(at(17, 6), listOf(15.0, 25.0, 15.0))
        assertEquals(1, AlertChecker.findWindows(alert(), ok, today).size)
        val low = hours(at(17, 6), listOf(15.0, 14.9, 15.0, 15.0))
        assertTrue(AlertChecker.findWindows(alert(), low, today).isEmpty())
        val high = hours(at(17, 6), listOf(25.0, 25.1, 25.0, 25.0))
        assertTrue(AlertChecker.findWindows(alert(), high, today).isEmpty())
    }

    @Test
    fun directionExclue() {
        val pts = hours(at(17, 6), List(5) { 18.0 }, dir = 90)
        assertTrue(AlertChecker.findWindows(alert(sectors = setOf(6)), pts, today).isEmpty())
    }

    @Test
    fun secteurNordEnveloppe() {
        assertEquals(0, AlertChecker.sector(350))
        assertEquals(0, AlertChecker.sector(22))
        assertEquals(1, AlertChecker.sector(23))
        assertEquals(7, AlertChecker.sector(337))
        assertEquals(0, AlertChecker.sector(360))
        val pts = hours(at(17, 6), List(4) { 18.0 }, dir = 350)
        assertEquals(1, AlertChecker.findWindows(alert(sectors = setOf(0)), pts, today).size)
    }

    @Test
    fun trancheNonCocheeCoupeLeCreneau() {
        val pts = hours(at(17, 9), List(9) { 18.0 })
        val ws = AlertChecker.findWindows(alert(blocks = setOf(3, 5)), pts, today)
        assertEquals(listOf(at(17, 9), at(17, 15)), ws.map { it.start })
        assertEquals(listOf(at(17, 12), at(17, 18)), ws.map { it.endExclusive })
    }

    @Test
    fun jourNonCocheIgnore() {
        val pts = hours(at(17, 9), List(6) { 18.0 })
        assertTrue(AlertChecker.findWindows(alert(days = setOf(6, 7)), pts, today).isEmpty())
    }

    @Test
    fun horizonRespecte() {
        val pts = hours(at(17, 0), List(24 * 4) { 18.0 })
        val ws = AlertChecker.findWindows(alert(horizonTo = 2), pts, today)
        assertTrue(ws.isNotEmpty())
        assertTrue(ws.all { it.endExclusive <= at(19, 0) })
    }

    @Test
    fun trouDansLesDonneesCoupe() {
        val pts = hours(at(17, 6), List(3) { 18.0 }) + hours(at(17, 10), List(3) { 18.0 })
        assertEquals(2, AlertChecker.findWindows(alert(), pts, today).size)
    }

    @Test
    fun alerteGardeSesCoordonnees() {
        val a = alert().copy(enabled = false)
        assertEquals(48.66, a.lat, 0.0)
        assertEquals(-2.03, a.lon, 0.0)
        assertEquals("Sillon", a.spotName)
    }

    @Test
    fun textes() {
        val a = alert(sectors = setOf(6, 5, 7))
        assertEquals("Vent : 15 - 25 kt, directions : SO,O,NO", AlertChecker.defaultText(a))
        val w = AlertWindow(at(19, 12), at(19, 18), 17, 22, 28, 6)
        assertEquals("Sillon — sam. 12h-18h : 17-22 kt O (rafales 28)", AlertChecker.notificationText(a, w))
        val w2 = AlertWindow(at(19, 21), at(20, 0), 17, 17, null, 6)
        assertEquals("Sillon — sam. 21h-24h : 17 kt O", AlertChecker.notificationText(a, w2))
    }

    // --- Directions intermédiaires (SSO…) rattachées aux deux secteurs voisins ---

    @Test
    fun directionIntermediaireDeuxSecteurs() {
        assertEquals(setOf(4, 5), AlertChecker.sectorsOf(202))   // SSO -> S et SO
        assertEquals(setOf(4, 5), AlertChecker.sectorsOf(195))
        assertEquals(setOf(4, 5), AlertChecker.sectorsOf(212))
        assertEquals(setOf(4), AlertChecker.sectorsOf(185))      // S
        assertEquals(setOf(5), AlertChecker.sectorsOf(225))      // SO
        assertEquals(setOf(7, 0), AlertChecker.sectorsOf(340))   // NNO -> NO et N
        assertEquals(setOf(0), AlertChecker.sectorsOf(355))      // N
    }

    @Test
    fun ssoValideUneAlerteSOouS() {
        val pts = hours(at(17, 9), List(4) { 18.0 }, dir = 200)
        assertEquals(1, AlertChecker.findWindows(alert(sectors = setOf(5)), pts, today).size)
        assertEquals(1, AlertChecker.findWindows(alert(sectors = setOf(4)), pts, today).size)
        assertTrue(AlertChecker.findWindows(alert(sectors = setOf(6)), pts, today).isEmpty())
    }

    // --- Barre du tableau (créneaux de la prévision des notifications) ---

    private fun col(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m)
    private val creneau = AlertWindow(col(19, 12), col(19, 18), 16, 21, 28, 6)

    @Test
    fun barreColonnesHoraires() {
        val cols = (10..19).map { col(19, it) }
        val f = AlertChecker.windowFlags(listOf(creneau), cols, 60)
        assertEquals((10..19).map { it in 12..17 }, f.toList())
    }

    @Test
    fun barreColonnesQuartDHeure() {
        val cols = listOf(col(19, 11, 45), col(19, 12, 0), col(19, 17, 45), col(19, 18, 0))
        assertEquals(listOf(false, true, true, false), AlertChecker.windowFlags(listOf(creneau), cols, 15).toList())
    }

    @Test
    fun barreColonnesTroisHeuresChevauchement() {
        // colonnes GFS 9h, 12h, 15h, 18h : 9h-12h ne touche pas 12h-18h, 18h non plus
        val cols = listOf(col(19, 9), col(19, 12), col(19, 15), col(19, 18))
        assertEquals(listOf(false, true, true, false), AlertChecker.windowFlags(listOf(creneau), cols, 180).toList())
        // un créneau 13h-16h touche la colonne 12h (12h-15h) et 15h (15h-18h)
        val court = AlertWindow(col(19, 13), col(19, 16), 16, 21, null, 6)
        assertEquals(listOf(false, true, true, false), AlertChecker.windowFlags(listOf(court), cols, 180).toList())
    }

    @Test
    fun barrePlusieursCreneaux() {
        val autre = AlertWindow(col(20, 9), col(20, 12), 16, 21, null, 6)
        val cols = listOf(col(19, 13), col(19, 20), col(20, 10))
        assertEquals(listOf(true, false, true), AlertChecker.windowFlags(listOf(creneau, autre), cols, 60).toList())
    }

    @Test
    fun barreAucunCreneau() {
        assertTrue(AlertChecker.windowFlags(emptyList(), listOf(col(19, 13)), 60).none { it })
    }
}
