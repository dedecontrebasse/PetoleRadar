package com.example.aromepistmalo

import com.google.gson.annotations.SerializedName
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url

data class OpenMeteoResponse(
    @SerializedName("minutely_15") val minutely15: MeteoSeriesData?,
    @SerializedName("hourly") val hourly: MeteoSeriesData?
)

data class MeteoSeriesData(
    val time: Array<String>,
    @SerializedName("temperature_2m") val temperature2m: DoubleArray,
    val precipitation: DoubleArray,
    @SerializedName("wind_speed_10m") val windSpeed10m: DoubleArray,
    @SerializedName("wind_gusts_10m") val windGusts10m: DoubleArray,
    @SerializedName("wind_direction_10m") val windDirection10m: IntArray
)

data class MarineResponse(
    @SerializedName("hourly") val hourly: MarineHourlyData?
)

data class MarineHourlyData(
    val time: Array<String>,
    @SerializedName("wave_height") val waveHeight: Array<Double?>,
    @SerializedName("wave_period") val wavePeriod: Array<Double?>
)

data class ModelMetaResponse(
    @SerializedName("last_run_initialisation_time") val lastRunInitTime: Long
)

data class MetarStationResponse(
    val icaoId: String?,
    val name: String?,
    val obsTime: Long?,
    val temp: Double?,
    val wdir: Int?,
    val wspd: Int?,
    val wgst: Int?,
    val altim: Double?,
    val rawOb: String?,
    val lat: Double?,
    val lon: Double?
)

data class OpenWindMapLiveResponse(
    val data: OpenWindMapStationData?
)

data class OpenWindMapStationData(
    val id: Int?,
    val measurements: OpenWindMapMeasurements?,
    val status: OpenWindMapStatus?
)

data class OpenWindMapMeasurements(
    val date: String?,
    @SerializedName("wind_heading") val windHeading: Double?,
    @SerializedName("wind_speed_avg") val windSpeedAvg: Double?,
    @SerializedName("wind_speed_max") val windSpeedMax: Double?,
    @SerializedName("wind_speed_min") val windSpeedMin: Double?
)

data class OpenWindMapStatus(
    val state: String?
)

data class OpenWindMapArchiveResponse(
    val data: List<List<Any?>>?
)

interface OpenMeteoMultiApi {
    @GET("v1/meteofrance")
    suspend fun getAromePi(
        @Query("latitude") lat: Double = 48.6650,
        @Query("longitude") lon: Double = -2.0350,
        @Query("minutely_15") variables: String = "temperature_2m,precipitation,wind_speed_10m,wind_gusts_10m,wind_direction_10m",
        @Query("wind_speed_unit") windUnit: String = "kn",
        @Query("forecast_minutely_15") steps: Int = 36,
        @Query("timezone") timezone: String = "Europe/Paris"
    ): OpenMeteoResponse

    @GET("v1/meteofrance")
    suspend fun getAromeHd(
        @Query("latitude") lat: Double = 48.6650,
        @Query("longitude") lon: Double = -2.0350,
        @Query("hourly") variables: String = "temperature_2m,precipitation,wind_speed_10m,wind_gusts_10m,wind_direction_10m",
        @Query("wind_speed_unit") windUnit: String = "kn",
        @Query("forecast_days") days: Int = 3,
        @Query("timezone") timezone: String = "Europe/Paris"
    ): OpenMeteoResponse

    @GET("v1/gfs")
    suspend fun getGfs(
        @Query("latitude") lat: Double = 48.6650,
        @Query("longitude") lon: Double = -2.0350,
        @Query("hourly") variables: String = "temperature_2m,precipitation,wind_speed_10m,wind_gusts_10m,wind_direction_10m",
        @Query("wind_speed_unit") windUnit: String = "kn",
        @Query("forecast_days") days: Int = 14,
        @Query("timezone") timezone: String = "Europe/Paris"
    ): OpenMeteoResponse

    @GET
    suspend fun getMarineWaves(
        @Url fullUrl: String,
        @Query("latitude") lat: Double = 48.6650,
        @Query("longitude") lon: Double = -2.0350,
        @Query("hourly") variables: String = "wave_height,wave_period",
        @Query("forecast_days") days: Int = 7,
        @Query("timezone") timezone: String = "Europe/Paris"
    ): MarineResponse

    @GET("data/meteofrance_arome_france_hd_15min/static/meta.json")
    suspend fun getMetaAromePi(): ModelMetaResponse

    @GET("data/meteofrance_arome_france_hd/static/meta.json")
    suspend fun getMetaAromeHd(): ModelMetaResponse

    @GET("data/ncep_gfs025/static/meta.json")
    suspend fun getMetaGfs(): ModelMetaResponse

    @GET
    suspend fun getMetarHistory(
        @Url fullUrl: String
    ): Response<List<MetarStationResponse>>

    @GET
    suspend fun getRawText(
        @Url fullUrl: String
    ): Response<ResponseBody>

    @GET
    suspend fun getOpenWindMapLive(
        @Url fullUrl: String
    ): OpenWindMapLiveResponse

    @GET
    suspend fun getOpenWindMapArchive(
        @Url fullUrl: String
    ): OpenWindMapArchiveResponse
}
