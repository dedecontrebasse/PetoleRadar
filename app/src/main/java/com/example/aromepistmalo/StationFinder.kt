package com.example.aromepistmalo

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }

    fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    private val POINTS = arrayOf(
        "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
        "S", "SSO", "SO", "OSO", "O", "ONO", "NO", "NNO"
    )

    fun compass(deg: Double): String = POINTS[((deg / 22.5).roundToInt()) % 16]

    /** Ex. "11 km OSO" (de l'origine vers la cible). */
    fun label(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): String {
        val km = distanceKm(fromLat, fromLon, toLat, toLon)
        val dir = compass(bearingDeg(fromLat, fromLon, toLat, toLon))
        return if (km < 1.0) "< 1 km $dir" else "${km.roundToInt()} km $dir"
    }
}

/**
 * Trouve les anémomètres proches d'un lieu :
 *  - catalogue Holfuy/OpenWindMap/METAR connu (zone Saint-Malo),
 *  - toutes les balises OpenWindMap (Pioupiou) en ligne,
 *  - les stations METAR (aéroports) dans la zone.
 */
class StationFinder(private val api: OpenMeteoMultiApi) {

    companion object {
        const val RADIUS_KM = 70.0
        const val MAX_STATIONS = 25
    }

    private val cache = HashMap<String, List<AnemometerStation>>()
    private var holfuyAll: List<AnemometerStation>? = null
    private var openWindMapAll: List<AnemometerStation>? = null

    suspend fun preloadMasterCatalogs() = coroutineScope {
        val job1 = launch { runCatching { holfuyStations() } }
        val job2 = launch { runCatching { openWindMapStations() } }
        job1.join()
        job2.join()
    }

    suspend fun find(spot: Spot): List<AnemometerStation> {
        val key = "${spot.lat},${spot.lon}"
        cache[key]?.let { return it }

        val found = ArrayList<Pair<Double, AnemometerStation>>()
        fun add(st: AnemometerStation) {
            val d = Geo.distanceKm(spot.lat, spot.lon, st.lat, st.lon)
            if (d > RADIUS_KM) return
            val lbl = Geo.label(spot.lat, spot.lon, st.lat, st.lon)
            found.add(d to st.copy(distanceLabel = lbl))
        }

        AnemometerCatalog.stations.forEach { add(it) }
        val knownIds = AnemometerCatalog.stations.map { it.id }.toSet()

        var networkOk = true
        try {
            for (st in holfuyStations()) {
                if (st.id !in knownIds) add(st)
            }
        } catch (_: Exception) {
            networkOk = false
        }
        try {
            for (st in openWindMapStations()) {
                if (st.id !in knownIds) add(st)
            }
        } catch (_: Exception) {
            networkOk = false
        }
        try {
            for (st in metarStations(spot)) {
                if (st.id !in knownIds) add(st)
            }
        } catch (_: Exception) {
            networkOk = false
        }

        val result = found.sortedBy { it.first }.take(MAX_STATIONS).map { it.second }
        if (networkOk) cache[key] = result
        return result
    }

    private fun JsonObject.obj(k: String): JsonObject? =
        get(k)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.str(k: String): String? =
        get(k)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.num(k: String): Double? =
        get(k)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble }.getOrNull() }

    private fun shortOf(name: String): String =
        name.substringBefore(",").substringBefore(" — ").trim().take(14)

    private suspend fun holfuyStations(): List<AnemometerStation> {
        holfuyAll?.let { return it }
        val resp = try { api.getRawText("https://holfuy.com/puget/mkrs.php") } catch (_: Exception) { return emptyList() }
        if (!resp.isSuccessful) return emptyList()
        val body = resp.body()?.string().orEmpty()
        if (body.isBlank()) return emptyList()

        val out = ArrayList<AnemometerStation>()
        val regex = Regex("""<marker\s+station="(\d+)"\s+lat="([^"]+)"\s+lng="([^"]+)"(?:\s+s_name="([^"]*)")?""", RegexOption.IGNORE_CASE)
        for (match in regex.findAll(body)) {
            try {
                val id = match.groupValues[1]
                val lat = match.groupValues[2].toDoubleOrNull() ?: continue
                val lon = match.groupValues[3].toDoubleOrNull() ?: continue
                if (lat == 0.0 && lon == 0.0) continue
                val rawSName = match.groupValues.getOrNull(4)?.trim().orEmpty()
                val displayName = if (rawSName.isNotBlank() && !rawSName.startsWith("#")) "Holfuy #$id — $rawSName" else "Balise Holfuy #$id"
                val shortName = if (rawSName.isNotBlank() && !rawSName.startsWith("#")) rawSName.take(14) else "Holfuy #$id"

                out.add(
                    AnemometerStation(
                        id = id,
                        name = displayName,
                        shortName = shortName,
                        distanceLabel = "",
                        source = AnemometerSource.HOLFUY,
                        subtitle = "Balise Holfuy #$id • Direct + 48h",
                        lat = lat,
                        lon = lon
                    )
                )
            } catch (_: Exception) {
            }
        }
        holfuyAll = out
        return out
    }

    private suspend fun openWindMapStations(): List<AnemometerStation> {
        openWindMapAll?.let { return it }
        val resp = api.getRawText("https://api.pioupiou.fr/v1/live/all")
        if (!resp.isSuccessful) return emptyList()
        val body = resp.body()?.string().orEmpty()
        val data = JsonParser().parse(body).asJsonObject.getAsJsonArray("data")
            ?: return emptyList()

        val out = ArrayList<AnemometerStation>()
        for (el in data) {
            try {
                val o = el.asJsonObject
                val id = o.num("id")?.toInt() ?: continue
                val loc = o.obj("location") ?: continue
                val lat = loc.num("latitude") ?: continue
                val lon = loc.num("longitude") ?: continue
                val state = o.obj("status")?.str("state")
                if (state != null && state != "on") continue
                val name = o.obj("meta")?.str("name")?.takeIf { it.isNotBlank() } ?: "Windbird #$id"
                out.add(
                    AnemometerStation(
                        id = id.toString(),
                        name = name,
                        shortName = shortOf(name),
                        distanceLabel = "",
                        source = AnemometerSource.OPENWINDMAP,
                        subtitle = "Windbird #$id • Direct + 48h",
                        lat = lat,
                        lon = lon
                    )
                )
            } catch (_: Exception) {
            }
        }
        openWindMapAll = out
        return out
    }

    private suspend fun metarStations(spot: Spot): List<AnemometerStation> {
        val dLat = RADIUS_KM / 111.0
        val dLon = RADIUS_KM / (111.0 * cos(Math.toRadians(spot.lat)).coerceAtLeast(0.1))
        fun f(v: Double) = String.format(Locale.US, "%.3f", v)
        val url = "https://aviationweather.gov/api/data/metar?bbox=" +
            "${f(spot.lat - dLat)},${f(spot.lon - dLon)},${f(spot.lat + dLat)},${f(spot.lon + dLon)}" +
            "&format=json"
        val resp = api.getMetarHistory(url)
        val list = resp.body().orEmpty()

        val seen = HashSet<String>()
        val out = ArrayList<AnemometerStation>()
        for (m in list) {
            val icao = m.icaoId ?: continue
            val lat = m.lat ?: continue
            val lon = m.lon ?: continue
            if (!seen.add(icao)) continue
            val name = m.name?.substringBefore(",")?.trim()?.takeIf { it.isNotEmpty() } ?: icao
            out.add(
                AnemometerStation(
                    id = icao,
                    name = "$name — $icao",
                    shortName = shortOf(name),
                    distanceLabel = "",
                    source = AnemometerSource.METAR,
                    subtitle = "Station METAR $icao • 48h",
                    lat = lat,
                    lon = lon
                )
            )
        }
        return out
    }
}
