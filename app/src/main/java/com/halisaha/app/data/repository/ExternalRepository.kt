package com.halisaha.app.data.repository

import com.halisaha.app.data.remote.ApiClient
import com.halisaha.app.data.remote.RatesResponse
import java.time.LocalDate

data class HourWeather(val temperature: Double?, val rainChance: Int?, val code: Int?)
data class WeatherNow(val place: String, val temperature: Double, val code: Int?, val windSpeed: Double?)

/** Web API çağrılarını saran katman. Ekranlar Retrofit'i doğrudan bilmez. */
object ExternalRepository {
    private val holidayCache = mutableMapOf<Int, Map<String, String>>()
    private var ratesCache: RatesResponse? = null

    /** Seçilen gün için saat -> hava tahmini (Open-Meteo) */
    suspend fun hourlyWeather(lat: Double, lon: Double, date: String): Map<Int, HourWeather> {
        val block = ApiClient.weather.hourly(lat, lon, date, date).hourly ?: return emptyMap()
        val times = block.time.orEmpty()
        return times.mapIndexedNotNull { i, time ->
            // time örneği: "2026-11-18T19:00"
            val hour = time.substringAfter('T').take(2).toIntOrNull() ?: return@mapIndexedNotNull null
            hour to HourWeather(
                block.temperature?.getOrNull(i),
                block.rainChance?.getOrNull(i),
                block.weatherCode?.getOrNull(i)
            )
        }.toMap()
    }

    suspend fun currentWeather(lat: Double, lon: Double, place: String): WeatherNow? {
        val c = ApiClient.weather.current(lat, lon).current ?: return null
        return WeatherNow(place, c.temperature ?: return null, c.weatherCode, c.windSpeed)
    }

    /** İki tarih arasındaki resmi tatiller: "yyyy-MM-dd" -> "Cumhuriyet Bayramı" (Nager.Date) */
    suspend fun holidaysBetween(start: LocalDate, end: LocalDate): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (year in start.year..end.year) {
            val map = holidayCache.getOrPut(year) {
                ApiClient.holidays.publicHolidays(year).mapNotNull { h ->
                    val d = h.date ?: return@mapNotNull null
                    d to (h.localName ?: h.name ?: "Resmi tatil")
                }.toMap()
            }
            result.putAll(map)
        }
        return result
    }

    /** TRY -> USD/EUR kurları (Frankfurter). Oturum boyunca önbelleklenir. */
    suspend fun rates(): RatesResponse = ratesCache ?: ApiClient.currency.latest().also { ratesCache = it }
}
