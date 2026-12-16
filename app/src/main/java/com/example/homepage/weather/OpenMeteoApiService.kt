package com.example.homepage.weather

import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface OpenMeteoForecastService {
    @GET("v1/forecast")
    suspend fun getCurrentWeather(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m",
        @Query("timezone") timezone: String = "auto"
    ): Response<ResponseBody>
}

interface OpenMeteoGeocodingService {
    @GET("v1/search")
    suspend fun searchCities(
        @Query("name") query: String,
        @Query("count") count: Int = 8,
        @Query("language") language: String = "en",
        @Query("format") format: String = "json"
    ): Response<ResponseBody>
}

interface ReverseGeocodingService {
    @GET("data/reverse-geocode-client")
    suspend fun reverseGeocode(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("localityLanguage") language: String = "en"
    ): Response<ResponseBody>
}

data class ParsedForecastPayload(
    val temperatureC: Double,
    val feelsLikeC: Double?,
    val weatherCode: Int,
    val conditionLabel: String,
    val isDay: Boolean,
    val windSpeedKmh: Double?
)

data class ResolvedPlaceName(
    val city: String,
    val region: String = "",
    val country: String = ""
)

object WeatherApiClient {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val forecastService: OpenMeteoForecastService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(httpClient)
            .build()
            .create(OpenMeteoForecastService::class.java)
    }

    val geocodingService: OpenMeteoGeocodingService by lazy {
        Retrofit.Builder()
            .baseUrl("https://geocoding-api.open-meteo.com/")
            .client(httpClient)
            .build()
            .create(OpenMeteoGeocodingService::class.java)
    }

    val reverseGeocodingService: ReverseGeocodingService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.bigdatacloud.net/")
            .client(httpClient)
            .build()
            .create(ReverseGeocodingService::class.java)
    }

    fun parseForecastJson(rawJson: String): ParsedForecastPayload? {
        return runCatching {
            val root = JSONObject(rawJson)
            val current = root.optJSONObject("current") ?: return null
            if (!current.has("temperature_2m")) return null
            val temp = current.getDouble("temperature_2m")
            val feelsLike = if (current.has("apparent_temperature") && !current.isNull("apparent_temperature")) {
                current.getDouble("apparent_temperature")
            } else {
                null
            }
            val weatherCode = current.optInt("weather_code", 0)
            val isDay = current.optInt("is_day", 1) == 1
            val windSpeed = if (current.has("wind_speed_10m") && !current.isNull("wind_speed_10m")) {
                current.getDouble("wind_speed_10m")
            } else {
                null
            }
            val (label, _) = WmoWeatherMapper.describe(weatherCode)
            ParsedForecastPayload(
                temperatureC = temp,
                feelsLikeC = feelsLike,
                weatherCode = weatherCode,
                conditionLabel = label,
                isDay = isDay,
                windSpeedKmh = windSpeed
            )
        }.getOrNull()
    }

    fun parseCitySearchJson(rawJson: String): List<CitySearchResult> {
        return runCatching {
            val root = JSONObject(rawJson)
            val results = root.optJSONArray("results") ?: return emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val name = item.optString("name").trim()
                    if (name.isEmpty()) continue
                    add(
                        CitySearchResult(
                            id = item.optLong("id", i.toLong()),
                            name = name,
                            admin1 = item.optString("admin1").trim(),
                            country = item.optString("country").trim(),
                            latitude = item.optDouble("latitude", Double.NaN),
                            longitude = item.optDouble("longitude", Double.NaN)
                        )
                    )
                }
            }.filter { !it.latitude.isNaN() && !it.longitude.isNaN() }
        }.getOrDefault(emptyList())
    }

    fun parseReverseGeocodeJson(rawJson: String): ResolvedPlaceName? {
        return runCatching {
            val root = JSONObject(rawJson)
            val city = root.optString("city").trim()
                .ifBlank { root.optString("locality").trim() }
                .ifBlank { root.optString("principalSubdivision").trim() }
            if (city.isBlank()) return null
            ResolvedPlaceName(
                city = city,
                region = root.optString("principalSubdivision").trim(),
                country = root.optString("countryName").trim()
            )
        }.getOrNull()
    }
}
