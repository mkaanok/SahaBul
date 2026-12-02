package com.halisaha.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Kullanıcıya gösterilecek, uygulamanın kendi ürettiği hata */
class AppException(message: String) : Exception(message)

/** Firebase / ağ hatalarını anlaşılır Türkçe mesajlara çevirir. */
fun Throwable.toUserMessage(): String = when (this) {
    is AppException -> message ?: "Bir hata oluştu."
    is FirebaseNetworkException -> "İnternet bağlantınızı kontrol edin."
    is FirebaseAuthException -> when (errorCode) {
        "ERROR_INVALID_EMAIL" -> "Geçersiz e-posta adresi."
        "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> "E-posta veya şifre hatalı."
        "ERROR_USER_NOT_FOUND" -> "Bu e-posta ile kayıtlı kullanıcı yok."
        "ERROR_EMAIL_ALREADY_IN_USE" -> "Bu e-posta zaten kullanımda."
        "ERROR_WEAK_PASSWORD" -> "Şifre en az 6 karakter olmalı."
        "ERROR_USER_DISABLED" -> "Bu hesap devre dışı bırakılmış."
        "ERROR_TOO_MANY_REQUESTS" -> "Çok fazla deneme yapıldı, biraz sonra tekrar deneyin."
        "ERROR_REQUIRES_RECENT_LOGIN" -> "Bu işlem için çıkış yapıp tekrar giriş yapmalısınız."
        else -> localizedMessage ?: "Kimlik doğrulama hatası."
    }
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Bu işlem için yetkiniz yok."
        FirebaseFirestoreException.Code.UNAVAILABLE -> "Sunucuya ulaşılamıyor, bağlantınızı kontrol edin."
        else -> localizedMessage ?: "Veritabanı hatası."
    }
    is java.io.IOException -> "Ağ hatası: servise ulaşılamadı."
    else -> localizedMessage ?: "Beklenmeyen bir hata oluştu."
}

private val TR: Locale = Locale.forLanguageTag("tr-TR")

/** Para birimi biçimlendirme: 1250.0 -> "₺1.250" */
fun formatTL(amount: Double): String =
    NumberFormat.getCurrencyInstance(TR).apply { maximumFractionDigits = 0 }.format(amount)

/** Tarih/saat yardımcıları. Tüm hesaplar Türkiye saatine göre yapılır. */
object DateUtils {
    val zone: ZoneId = ZoneId.of("Europe/Istanbul")

    fun today(): LocalDate = LocalDate.now(zone)
    fun currentHour(): Int = LocalTime.now(zone).hour
    fun nextDays(count: Int): List<LocalDate> = (0 until count).map { today().plusDays(it.toLong()) }

    fun dayName(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE", TR))
    fun monthShort(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("MMM", TR))

    /** "2026-11-18" -> "18 Kasım 2026, Çarşamba" */
    fun pretty(date: String): String = runCatching {
        LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", TR))
    }.getOrDefault(date)

    /** 23 -> "23:00 - 00:00" */
    fun slotLabel(hour: Int): String = "%02d:00 - %02d:00".format(hour % 24, (hour + 1) % 24)

    fun hourRange(open: Int, close: Int): String = "%02d:00 - %02d:00".format(open % 24, close % 24)

    fun dateTime(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", TR))

    /** Saat dilimi başladıysa ya da geçtiyse artık rezerve edilemez. */
    fun isPast(date: String, hour: Int): Boolean {
        val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return true
        val t = today()
        return d.isBefore(t) || (d == t && hour <= currentHour())
    }
}

/**
 * Fotoğraf işleme. Firebase Storage artık ücretli plan gerektirdiği için fotoğraflar
 * küçültülüp sıkıştırılarak Base64 metni hâlinde doğrudan Firestore belgesinde saklanır.
 */
object ImageUtils {
    fun uriToBase64(context: Context, uri: Uri, maxSize: Int = 800, quality: Int = 60): String? {
        val resolver = context.contentResolver
        // 1) Önce sadece boyutları oku (belleğe tüm resmi yüklemeden)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        // 2) 2'nin katları ile kaba küçültme (OutOfMemory'yi önler)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        // 3) Hassas küçültme
        val scale = minOf(1f, maxSize.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true
        ) else bitmap
        // 4) JPEG sıkıştır ve Base64'e çevir
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun decode(data: String): ImageBitmap? = runCatching {
        val bytes = Base64.decode(data, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

/** GPS SENSÖRÜ: kullanıcının konumunu alır ve sahalara mesafe hesaplar. */
object LocationHelper {
    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // izin, çağırmadan önce hasPermission ile kontrol ediliyor
    suspend fun current(context: Context): Location? {
        if (!hasPermission(context)) return null
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
                ?: client.lastLocation.await()
        } catch (e: Exception) {
            null
        }
    }

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val result = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, result)
        return result[0] / 1000.0
    }
}

/** Open-Meteo hava kodlarını (WMO) emoji + Türkçe açıklamaya çevirir. */
object WeatherText {
    fun emoji(code: Int?): String = when (code) {
        0 -> "☀️"
        1, 2 -> "🌤️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..57 -> "🌦️"
        in 61..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }

    fun description(code: Int?): String = when (code) {
        0 -> "Açık"
        1, 2 -> "Parçalı bulutlu"
        3 -> "Kapalı"
        45, 48 -> "Sisli"
        in 51..57 -> "Çisenti"
        in 61..67 -> "Yağmurlu"
        in 80..82 -> "Sağanak yağış"
        in 71..77, 85, 86 -> "Karlı"
        in 95..99 -> "Gök gürültülü fırtına"
        else -> "Bilinmiyor"
    }

    fun isWet(code: Int?): Boolean = code != null && code >= 51
}
