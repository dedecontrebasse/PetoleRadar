package com.example.aromepistmalo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class AnemometerSource(val label: String) {
    HOLFUY("Holfuy"),
    OPENWINDMAP("OpenWindMap"),
    METAR("METAR")
}

data class AnemometerStation(
    val id: String,
    val name: String,
    val shortName: String,
    val distanceLabel: String,
    val source: AnemometerSource,
    val subtitle: String,
    val lat: Double = 0.0,
    val lon: Double = 0.0
)

data class AnemometerSlot(
    val timestampMs: Long,
    val dayLabel: String,
    val timeLabel: String,
    val windAvgKnt: Int,
    val windGustKnt: Int?,
    val windMinKnt: Int?,
    val windDirDeg: Int?,
    val tempC: Double?,
    val pressureHpa: Int?
)

data class AnemometerReport(
    val station: AnemometerStation,
    val slots: List<AnemometerSlot>,
    val latestTimestampMs: Long?,
    val latestAvgKnt: Int?,
    val latestGustKnt: Int?,
    val latestDirDeg: Int?,
    val statusMessage: String? = null,
    val fetchTimeMs: Long? = System.currentTimeMillis()
) {
    fun hasNoData(): Boolean {
        return slots.isEmpty() || latestAvgKnt == null
    }

    fun isWithinOneHour(nowMs: Long = System.currentTimeMillis()): Boolean {
        val ts = latestTimestampMs ?: return false
        val ageMs = nowMs - ts
        return ageMs in -15 * 60 * 1000L..3600L * 1000L
    }

    fun getShortLiveSummary(degresVersDirection: (Int) -> String): String? {
        val avg = latestAvgKnt ?: return null
        val gust = latestGustKnt
        val dirStr = latestDirDeg?.let { degresVersDirection(it) } ?: ""
        val windStr = if (gust != null && gust > avg) "$avg/$gust knt" else "$avg knt"
        return if (dirStr.isNotEmpty()) "$windStr $dirStr" else windStr
    }
}

object AnemometerCatalog {
    val stations: List<AnemometerStation> = listOf(
        AnemometerStation(
            id = "1474",
            name = "Lancieux — Golf",
            shortName = "Lancieux",
            distanceLabel = "11 km OSO",
            source = AnemometerSource.HOLFUY,
            subtitle = "Balise Emeraude Kite • Direct + 48h",
            lat = 48.605,
            lon = -2.156
        ),
        AnemometerStation(
            id = "LFRD",
            name = "Dinard — Pleurtuit",
            shortName = "Dinard",
            distanceLabel = "8 km SSO",
            source = AnemometerSource.METAR,
            subtitle = "Station aéroport LFRD • Météo-France",
            lat = 48.5877,
            lon = -2.0799
        ),
        AnemometerStation(
            id = "1475",
            name = "Saint-Lunaire — Décollé",
            shortName = "St-Lunaire",
            distanceLabel = "9 km O",
            source = AnemometerSource.HOLFUY,
            subtitle = "Balise Emeraude Kite • Direct + 48h",
            lat = 48.6345,
            lon = -2.115
        ),
        AnemometerStation(
            id = "1476",
            name = "Sables-d'Or-les-Pins",
            shortName = "Sables-d'Or",
            distanceLabel = "25 km O",
            source = AnemometerSource.HOLFUY,
            subtitle = "Centre Nautique Fréhel • Direct + 48h",
            lat = 48.6376,
            lon = -2.4
        ),
        AnemometerStation(
            id = "693",
            name = "Saint-Brieuc — Le Légué",
            shortName = "St-Brieuc L.",
            distanceLabel = "55 km O",
            source = AnemometerSource.HOLFUY,
            subtitle = "Balise Holfuy #693 • Direct + 48h",
            lat = 48.6479,
            lon = -2.8229
        ),
        AnemometerStation(
            id = "1107",
            name = "Paimpol — Loguivy",
            shortName = "Paimpol",
            distanceLabel = "65 km O",
            source = AnemometerSource.HOLFUY,
            subtitle = "Balise Holfuy #1107 • Direct + 48h",
            lat = 48.7057,
            lon = -2.9227
        ),
        AnemometerStation(
            id = "1106",
            name = "Bréhat — Ploubazlanec",
            shortName = "Bréhat",
            distanceLabel = "68 km O",
            source = AnemometerSource.HOLFUY,
            subtitle = "Balise Holfuy #1106 • Direct + 48h",
            lat = 48.7620,
            lon = -2.9861
        ),
        AnemometerStation(
            id = "1303",
            name = "Jullouville — Granville",
            shortName = "Jullouville H.",
            distanceLabel = "36 km ENE",
            source = AnemometerSource.HOLFUY,
            subtitle = "Balise Holfuy #1303 • Direct + 48h",
            lat = 48.9703,
            lon = -1.5615
        ),
        AnemometerStation(
            id = "1464",
            name = "Granville Sud — Baie Mt-St-Michel",
            shortName = "Granville S.",
            distanceLabel = "35 km NE",
            source = AnemometerSource.OPENWINDMAP,
            subtitle = "Windbird #1464 • Direct + 48h",
            lat = 48.81,
            lon = -1.59
        ),
        AnemometerStation(
            id = "1449",
            name = "Jullouville / Carolles",
            shortName = "Jullouville",
            distanceLabel = "36 km ENE",
            source = AnemometerSource.OPENWINDMAP,
            subtitle = "Windbird #1449 • Direct + 48h",
            lat = 48.77,
            lon = -1.57
        ),
        AnemometerStation(
            id = "LFRT",
            name = "Saint-Brieuc — Armor",
            shortName = "St-Brieuc",
            distanceLabel = "62 km OSO",
            source = AnemometerSource.METAR,
            subtitle = "Station aéroport LFRT • 48h",
            lat = 48.5436,
            lon = -2.8544
        ),
        AnemometerStation(
            id = "1456",
            name = "Binic — Côte du Goëlo",
            shortName = "Binic",
            distanceLabel = "58 km O",
            source = AnemometerSource.OPENWINDMAP,
            subtitle = "Windbird #1456 • Direct + 48h",
            lat = 48.6,
            lon = -2.823
        ),
        AnemometerStation(
            id = "EGJJ",
            name = "Jersey — Aéroport",
            shortName = "Jersey",
            distanceLabel = "62 km N",
            source = AnemometerSource.METAR,
            subtitle = "Jersey Met EGJJ • 48h",
            lat = 49.2079,
            lon = -2.1955
        )
    )
}

class AnemometerRepository(private val api: OpenMeteoMultiApi) {

    private val parisTz: TimeZone = TimeZone.getTimeZone("Europe/Paris")
    private val utcTz: TimeZone = TimeZone.getTimeZone("UTC")

    companion object {
        private const val MAX_DATA_AGE_MS = 2L * 3600L * 1000L
        private const val CACHE_TTL_MS = 5L * 60L * 1000L // 5 minutes cache TTL
    }

    private val reportCache = java.util.concurrent.ConcurrentHashMap<String, AnemometerReport>()

    fun getCachedReport(stationId: String): AnemometerReport? = reportCache[stationId]

    fun hasNoData(stationId: String): Boolean = reportCache[stationId]?.hasNoData() ?: false

    suspend fun fetchReport(station: AnemometerStation, forceRefresh: Boolean = false): AnemometerReport {
        val nowMs = System.currentTimeMillis()
        val cached = reportCache[station.id]
        if (!forceRefresh && cached != null && cached.latestTimestampMs != null) {
            val cacheAge = nowMs - (cached.fetchTimeMs ?: 0L)
            if (cacheAge < CACHE_TTL_MS) {
                return cached
            }
        }

        val report = try {
            when (station.source) {
                AnemometerSource.HOLFUY -> fetchHolfuy(station)
                AnemometerSource.OPENWINDMAP -> fetchOpenWindMap(station)
                AnemometerSource.METAR -> fetchMetar(station)
            }.copy(fetchTimeMs = nowMs)
        } catch (e: Exception) {
            cached ?: emptyReport(station, "Erreur chargement: ${e.message}")
        }

        reportCache[station.id] = report
        return report
    }

    private fun emptyReport(station: AnemometerStation, message: String): AnemometerReport {
        return AnemometerReport(
            station = station,
            slots = emptyList(),
            latestTimestampMs = null,
            latestAvgKnt = null,
            latestGustKnt = null,
            latestDirDeg = null,
            statusMessage = message
        )
    }

    private fun isFreshWithinTwoHours(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        val ageMs = nowMs - timestampMs
        return ageMs <= MAX_DATA_AGE_MS && ageMs >= -15 * 60 * 1000L
    }

    private fun buildFreshOrHiddenReport(
        station: AnemometerStation,
        slots: List<AnemometerSlot>,
        latestTimestampMs: Long,
        latestAvgKnt: Int?,
        latestGustKnt: Int?,
        latestDirDeg: Int?,
        forceOffline: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): AnemometerReport {
        val isFresh = !forceOffline && isFreshWithinTwoHours(latestTimestampMs, nowMs)
        if (!isFresh) {
            val fmtFull = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).apply { timeZone = parisTz }
            return AnemometerReport(
                station = station,
                slots = emptyList(),
                latestTimestampMs = latestTimestampMs,
                latestAvgKnt = null,
                latestGustKnt = null,
                latestDirDeg = null,
                statusMessage = "Données non affichées (> 2h • dernier relevé : ${fmtFull.format(Date(latestTimestampMs))})"
            )
        }

        return AnemometerReport(
            station = station,
            slots = slots,
            latestTimestampMs = latestTimestampMs,
            latestAvgKnt = latestAvgKnt,
            latestGustKnt = latestGustKnt,
            latestDirDeg = latestDirDeg,
            statusMessage = null
        )
    }

    private suspend fun fetchHolfuy(station: AnemometerStation): AnemometerReport {
        val nowMs = System.currentTimeMillis()
        val url = "https://holfuy.com/dynamic/graphs/tdarr${station.id}.js?v=${nowMs / 60000L}"
        val resp = api.getRawText(url)
        if (!resp.isSuccessful) {
            throw IllegalStateException("Holfuy HTTP ${resp.code()}")
        }
        val script = resp.body()?.string().orEmpty()
        val arrays = parseJsArrays(script)

        val rawTimes = arrays["unt"].orEmpty()
        val rawSpeed = arrays["gd_speed"].orEmpty()
        val rawGust = arrays["gd_gust"].orEmpty()
        val rawMin = arrays["gd_min_wind"].orEmpty()
        val rawDir = arrays["gd_direction"].orEmpty()
        val rawTemp = arrays["gd_temp"].orEmpty()

        val parser = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US).apply { timeZone = parisTz }

        data class RawSample(
            val ts: Long,
            val avgKnt: Double,
            val gustKnt: Double?,
            val minKnt: Double?,
            val dirDeg: Int?,
            val tempC: Double?
        )

        val samples = ArrayList<RawSample>(rawTimes.size)
        for (i in rawTimes.indices) {
            val tStr = rawTimes[i].trim('\'', '"', ' ')
            val ts = try { parser.parse(tStr)?.time } catch (_: Exception) { null } ?: continue
            val spdKmh = rawSpeed.getOrNull(i)?.toDoubleOrNull() ?: continue
            val gstKmh = rawGust.getOrNull(i)?.toDoubleOrNull()
            val minKmh = rawMin.getOrNull(i)?.toDoubleOrNull()
            val dirDeg = rawDir.getOrNull(i)?.toDoubleOrNull()?.roundToInt()
            val temp = rawTemp.getOrNull(i)?.toDoubleOrNull()

            samples.add(
                RawSample(
                    ts = ts,
                    avgKnt = spdKmh / 1.852,
                    gustKnt = gstKmh?.div(1.852),
                    minKnt = minKmh?.div(1.852),
                    dirDeg = dirDeg,
                    tempC = temp
                )
            )
        }

        if (samples.isEmpty()) {
            return emptyReport(station, "Aucune donnée disponible")
        }

        val latest = samples.last()
        val cutoff = latest.ts - 48L * 3600L * 1000L
        val recent = samples.filter { it.ts >= cutoff }

        val bucketMs = 10L * 60L * 1000L
        val grouped = recent.groupBy { (it.ts / bucketMs) * bucketMs }
        val formatDay = SimpleDateFormat("EEE dd", Locale.FRANCE).apply { timeZone = parisTz }
        val formatTime = SimpleDateFormat("HH:mm", Locale.FRANCE).apply { timeZone = parisTz }

        val slots = grouped.keys.sorted().map { bucketTs ->
            val group = grouped.getValue(bucketTs)
            val date = Date(bucketTs)
            AnemometerSlot(
                timestampMs = bucketTs,
                dayLabel = formatDay.format(date).replaceFirstChar { it.uppercase() },
                timeLabel = formatTime.format(date),
                windAvgKnt = group.map { it.avgKnt }.average().roundToInt(),
                windGustKnt = group.mapNotNull { it.gustKnt }.maxOrNull()?.roundToInt(),
                windMinKnt = group.mapNotNull { it.minKnt }.minOrNull()?.roundToInt(),
                windDirDeg = circularMeanDegrees(group.mapNotNull { it.dirDeg }),
                tempC = group.mapNotNull { it.tempC }.lastOrNull(),
                pressureHpa = null
            )
        }

        return buildFreshOrHiddenReport(
            station = station,
            slots = slots,
            latestTimestampMs = latest.ts,
            latestAvgKnt = latest.avgKnt.roundToInt(),
            latestGustKnt = latest.gustKnt?.roundToInt(),
            latestDirDeg = latest.dirDeg,
            nowMs = nowMs
        )
    }

    private suspend fun fetchOpenWindMap(station: AnemometerStation): AnemometerReport {
        val nowMs = System.currentTimeMillis()
        val startMs = nowMs - 48L * 3600L * 1000L
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = utcTz }
        val archiveUrl = "https://api.pioupiou.fr/v1/archive/${station.id}?start=${isoFmt.format(Date(startMs))}&stop=${isoFmt.format(Date(nowMs))}&format=json"
        val liveUrl = "https://api.pioupiou.fr/v1/live/${station.id}"

        val archiveResp = try { api.getOpenWindMapArchive(archiveUrl) } catch (_: Exception) { null }
        val liveResp = try { api.getOpenWindMapLive(liveUrl) } catch (_: Exception) { null }

        val isoMillisFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = utcTz }
        val isoSecFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = utcTz }

        fun parseUtcIso(str: String?): Long? {
            if (str.isNullOrBlank()) return null
            return try { isoMillisFmt.parse(str)?.time } catch (_: Exception) {
                try { isoSecFmt.parse(str)?.time } catch (_: Exception) { null }
            }
        }

        data class RawSample(
            val ts: Long,
            val avgKnt: Double,
            val gustKnt: Double?,
            val minKnt: Double?,
            val dirDeg: Int?
        )

        val samples = ArrayList<RawSample>()
        archiveResp?.data.orEmpty().forEach { row ->
            val ts = parseUtcIso(row.getOrNull(0) as? String) ?: return@forEach
            val minKmh = (row.getOrNull(3) as? Number)?.toDouble()
            val avgKmh = (row.getOrNull(4) as? Number)?.toDouble() ?: return@forEach
            val maxKmh = (row.getOrNull(5) as? Number)?.toDouble()
            val dir = (row.getOrNull(6) as? Number)?.toDouble()?.roundToInt()
            samples.add(
                RawSample(
                    ts = ts,
                    avgKnt = avgKmh / 1.852,
                    gustKnt = maxKmh?.div(1.852),
                    minKnt = minKmh?.div(1.852),
                    dirDeg = dir
                )
            )
        }

        val liveData = liveResp?.data
        val liveMeas = liveData?.measurements
        val liveTs = parseUtcIso(liveMeas?.date)
        val liveAvg = liveMeas?.windSpeedAvg?.div(1.852)
        val liveGust = liveMeas?.windSpeedMax?.div(1.852)
        val liveMin = liveMeas?.windSpeedMin?.div(1.852)
        val liveDir = liveMeas?.windHeading?.roundToInt()

        if (liveTs != null && liveAvg != null && (samples.isEmpty() || liveTs > samples.last().ts)) {
            samples.add(RawSample(liveTs, liveAvg, liveGust, liveMin, liveDir))
        }

        if (samples.isEmpty()) {
            return emptyReport(station, "Aucune donnée disponible")
        }

        val bucketMs = 10L * 60L * 1000L
        val grouped = samples.groupBy { (it.ts / bucketMs) * bucketMs }
        val formatDay = SimpleDateFormat("EEE dd", Locale.FRANCE).apply { timeZone = parisTz }
        val formatTime = SimpleDateFormat("HH:mm", Locale.FRANCE).apply { timeZone = parisTz }

        val slots = grouped.keys.sorted().map { bucketTs ->
            val group = grouped.getValue(bucketTs)
            val date = Date(bucketTs)
            AnemometerSlot(
                timestampMs = bucketTs,
                dayLabel = formatDay.format(date).replaceFirstChar { it.uppercase() },
                timeLabel = formatTime.format(date),
                windAvgKnt = group.map { it.avgKnt }.average().roundToInt(),
                windGustKnt = group.mapNotNull { it.gustKnt }.maxOrNull()?.roundToInt(),
                windMinKnt = group.mapNotNull { it.minKnt }.minOrNull()?.roundToInt(),
                windDirDeg = circularMeanDegrees(group.mapNotNull { it.dirDeg }),
                tempC = null,
                pressureHpa = null
            )
        }

        val latest = samples.last()
        val isOff = liveData?.status?.state == "off"

        return buildFreshOrHiddenReport(
            station = station,
            slots = slots,
            latestTimestampMs = latest.ts,
            latestAvgKnt = latest.avgKnt.roundToInt(),
            latestGustKnt = latest.gustKnt?.roundToInt(),
            latestDirDeg = latest.dirDeg,
            forceOffline = isOff,
            nowMs = nowMs
        )
    }

    private suspend fun fetchMetar(station: AnemometerStation): AnemometerReport {
        val nowMs = System.currentTimeMillis()
        val url48h = "https://aviationweather.gov/api/data/metar?ids=${station.id}&format=json&hours=48"
        var list = try {
            val resp = api.getMetarHistory(url48h)
            if (resp.isSuccessful && resp.code() != 204) resp.body().orEmpty() else emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        if (list.isEmpty()) {
            val urlLatest = "https://aviationweather.gov/api/data/metar?ids=${station.id}&format=json"
            val respLatest = api.getMetarHistory(urlLatest)
            if (respLatest.isSuccessful && respLatest.code() != 204) {
                list = respLatest.body().orEmpty()
            }
        }

        val sorted = list
            .filter { it.obsTime != null }
            .sortedBy { it.obsTime }

        if (sorted.isEmpty()) {
            return emptyReport(station, "Aucun METAR disponible")
        }

        val formatDay = SimpleDateFormat("EEE dd", Locale.FRANCE).apply { timeZone = parisTz }
        val formatTime = SimpleDateFormat("HH:mm", Locale.FRANCE).apply { timeZone = parisTz }

        val slots = sorted.map { m ->
            val ts = m.obsTime!! * 1000L
            val date = Date(ts)
            AnemometerSlot(
                timestampMs = ts,
                dayLabel = formatDay.format(date).replaceFirstChar { it.uppercase() },
                timeLabel = formatTime.format(date),
                windAvgKnt = m.wspd ?: 0,
                windGustKnt = m.wgst,
                windMinKnt = null,
                windDirDeg = m.wdir,
                tempC = m.temp,
                pressureHpa = m.altim?.roundToInt()
            )
        }

        val latest = slots.last()

        return buildFreshOrHiddenReport(
            station = station,
            slots = slots,
            latestTimestampMs = latest.timestampMs,
            latestAvgKnt = latest.windAvgKnt,
            latestGustKnt = latest.windGustKnt,
            latestDirDeg = latest.windDirDeg,
            nowMs = nowMs
        )
    }

    private fun parseJsArrays(script: String): Map<String, List<String>> {
        val result = HashMap<String, List<String>>()
        val regex = Regex("""var\s+(\w+)\s*=\s*\[([\s\S]*?)];""")
        for (match in regex.findAll(script)) {
            val name = match.groupValues[1]
            val body = match.groupValues[2].trim()
            val items = if (body.isEmpty()) emptyList() else body.split(',').map { it.trim() }
            result[name] = items
        }
        return result
    }

    private fun circularMeanDegrees(angles: List<Int>): Int? {
        if (angles.isEmpty()) return null
        var sinSum = 0.0
        var cosSum = 0.0
        for (deg in angles) {
            val rad = Math.toRadians(deg.toDouble())
            sinSum += sin(rad)
            cosSum += cos(rad)
        }
        var avgDeg = Math.toDegrees(atan2(sinSum, cosSum)).roundToInt()
        if (avgDeg < 0) avgDeg += 360
        return avgDeg % 360
    }
}