package com.example.aromepistmalo

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Alerte vent sur un spot. Les coordonnées sont copiées : l'alerte survit
 * à la suppression du favori.
 *
 * sectors : 0=N 1=NE 2=E 3=SE 4=S 5=SO 6=O 7=NO
 * blocks  : tranches de 3 h, 0 = 0-3 h … 7 = 21-24 h
 * days    : jours ISO, 1 = lundi … 7 = dimanche
 * horizon : jours de prévision, 1 = aujourd'hui
 */
data class WindAlert(
    val id: String,
    val spotName: String,
    val lat: Double,
    val lon: Double,
    val minKt: Int = 15,
    val maxKt: Int = 25,
    val sectors: Set<Int> = (0..7).toSet(),
    val minHours: Int = 3,
    val blocks: Set<Int> = setOf(3, 4, 5, 6),
    val days: Set<Int> = (1..7).toSet(),
    val horizonFrom: Int = 1,
    val horizonTo: Int = 4,
    val text: String = "",
    val enabled: Boolean = true
)

data class HourPoint(val time: LocalDateTime, val speedKt: Double, val gustKt: Double?, val dirDeg: Int)

data class AlertWindow(
    val start: LocalDateTime,
    val endExclusive: LocalDateTime,
    val minKt: Int,
    val maxKt: Int,
    val maxGustKt: Int?,
    val mainSector: Int
)

object AlertChecker {

    private val LABELS = arrayOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
    private val JOURS = arrayOf("lun.", "mar.", "mer.", "jeu.", "ven.", "sam.", "dim.")

    fun sector(deg: Int): Int = Math.floorMod(Math.floorDiv(deg * 2 + 45, 90), 8)

    /**
     * Secteurs d'alerte couverts par une direction, sur la rose à 16 directions du tableau :
     * une direction principale (S, SO…) donne son secteur, une intermédiaire (SSO…) ses deux voisins.
     */
    fun sectorsOf(deg: Int): Set<Int> {
        val norm = Math.floorMod(deg, 360)
        val k = (norm / 22.5).roundToInt() % 16
        return if (k % 2 == 0) setOf(k / 2) else setOf((k - 1) / 2, ((k + 1) / 2) % 8)
    }

    fun sectorLabel(i: Int): String = LABELS[Math.floorMod(i, 8)]

    fun defaultText(a: WindAlert): String =
        "Vent : ${a.minKt} - ${a.maxKt} kt, directions : " +
            a.sectors.sorted().joinToString(",") { sectorLabel(it) }

    private fun matches(a: WindAlert, p: HourPoint, today: LocalDate): Boolean {
        val d = p.time.toLocalDate()
        val offset = ChronoUnit.DAYS.between(today, d) + 1
        return offset in a.horizonFrom..a.horizonTo &&
            d.dayOfWeek.value in a.days &&
            p.time.hour / 3 in a.blocks &&
            p.speedKt >= a.minKt && p.speedKt <= a.maxKt &&
            sectorsOf(p.dirDeg).any { it in a.sectors }
    }

    fun findWindows(a: WindAlert, hours: List<HourPoint>, today: LocalDate): List<AlertWindow> {
        val out = ArrayList<AlertWindow>()
        val run = ArrayList<HourPoint>()
        fun flush() {
            if (run.size >= a.minHours) {
                val main = run.groupingBy { sector(it.dirDeg) }.eachCount().maxByOrNull { it.value }!!.key
                val gusts = run.mapNotNull { it.gustKt }
                out.add(
                    AlertWindow(
                        start = run.first().time,
                        endExclusive = run.last().time.plusHours(1),
                        minKt = run.minOf { it.speedKt }.roundToInt(),
                        maxKt = run.maxOf { it.speedKt }.roundToInt(),
                        maxGustKt = gusts.maxOrNull()?.roundToInt(),
                        mainSector = main
                    )
                )
            }
            run.clear()
        }
        for (p in hours.sortedBy { it.time }) {
            if (!matches(a, p, today)) { flush(); continue }
            if (run.isNotEmpty() && run.last().time.plusHours(1) != p.time) flush()
            run.add(p)
        }
        flush()
        return out
    }

    /**
     * Barre du tableau : une colonne [début, début + pas[ est marquée si elle chevauche
     * un créneau trouvé sur la prévision des notifications.
     */
    fun windowFlags(windows: List<AlertWindow>, colStarts: List<LocalDateTime>, stepMinutes: Long): BooleanArray =
        BooleanArray(colStarts.size) { i ->
            val s = colStarts[i]
            val e = s.plusMinutes(stepMinutes)
            windows.any { w -> s.isBefore(w.endExclusive) && w.start.isBefore(e) }
        }

    fun notificationText(a: WindAlert, w: AlertWindow): String {
        val jour = JOURS[w.start.dayOfWeek.value - 1]
        val fin = if (w.endExclusive.toLocalDate() != w.start.toLocalDate() && w.endExclusive.hour == 0) 24
            else w.endExclusive.hour
        val vent = if (w.minKt == w.maxKt) "${w.minKt} kt" else "${w.minKt}-${w.maxKt} kt"
        val rafales = w.maxGustKt?.let { " (rafales $it)" } ?: ""
        return "${a.spotName} — $jour ${w.start.hour}h-${fin}h : $vent ${sectorLabel(w.mainSector)}$rafales"
    }
}
