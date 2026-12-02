package com.halisaha.app.data.remote

import com.google.gson.annotations.SerializedName
import com.halisaha.app.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/*
 * ÜÇÜNCÜ TARAF WEB API'LERİ (isterde en az 2 istendi, 3 adet kullanıldı)
 * Üçü de ücretsiz ve API anahtarı gerektirmez.
 *
 * 1) Open-Meteo  -> Saha detay ekranında her saat diliminin hava tahmini,
 *                   ana ekranda anlık hava durumu
 * 2) Frankfurter -> Sepet ekranında toplam tutarın USD/EUR karşılığı
 * 3) Nager.Date  -> Saha detay ekranında tarih seçicide resmi tatil günleri
 */

// ---------------- 1) Open-Meteo hava durumu ----------------
interface WeatherApi {
    @GET("v1/forecast")
    suspend fun hourly(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("start_date") startDate: String,
        @Query("end_date") endDate: String,
        @Query("hourly") hourly: String = "temperature_2m,precipitation_probability,weather_code",
        @Query("timezone") timezone: String = "Europe/Istanbul"
    ): HourlyWeatherResponse

    @GET("v1/forecast")
    suspend fun current(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,weather_code,wind_speed_10m",
        @Query("timezone") timezone: String = "Europe/Istanbul"
    ): CurrentWeatherResponse
}

data class HourlyWeatherResponse(val hourly: HourlyBlock?)

data class HourlyBlock(
    val time: List<String>?,
    @SerializedName("temperature_2m") val temperature: List<Double?>?,
    @SerializedName("precipitation_probability") val rainChance: List<Int?>?,
    @SerializedName("weather_code") val weatherCode: List<Int?>?
)

data class CurrentWeatherResponse(val current: CurrentBlock?)

data class CurrentBlock(
    @SerializedName("temperature_2m") val temperature: Double?,
    @SerializedName("weather_code") val weatherCode: Int?,
    @SerializedName("wind_speed_10m") val windSpeed: Double?
)

// ---------------- 2) Frankfurter döviz kurları (Avrupa Merkez Bankası) ----------------
interface CurrencyApi {
    @GET("latest")
    suspend fun latest(
        @Query("from") from: String = "TRY",
        @Query("to") to: String = "USD,EUR"
    ): RatesResponse
}

data class RatesResponse(
    val amount: Double?,
    val base: String?,
    val date: String?,
    val rates: Map<String, Double>?
)

// ---------------- 3) Nager.Date resmi tatiller ----------------
interface HolidayApi {
    @GET("api/v3/PublicHolidays/{year}/{country}")
    suspend fun publicHolidays(
        @Path("year") year: Int,
        @Path("country") country: String = "TR"
    ): List<HolidayDto>
}

data class HolidayDto(val date: String?, val localName: String?, val name: String?)

/** Retrofit istemcilerini tek yerden üreten nesne (Singleton). */
object ApiClient {
    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(HttpLoggingInterceptor().apply {
                // Sadece debug sürümünde istekleri Logcat'e yaz
                level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC
                else HttpLoggingInterceptor.Level.NONE
            })
            .build()
    }

    private fun retrofit(baseUrl: String): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(http)
        .addConverterFactory(GsonConverterFactory.create()) // JSON -> Kotlin sınıfı
        .build()

    val weather: WeatherApi by lazy { retrofit("https://api.open-meteo.com/").create(WeatherApi::class.java) }
    val currency: CurrencyApi by lazy { retrofit("https://api.frankfurter.app/").create(CurrencyApi::class.java) }
    val holidays: HolidayApi by lazy { retrofit("https://date.nager.at/").create(HolidayApi::class.java) }
}
