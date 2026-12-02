package com.halisaha.app.data.model

import com.google.firebase.firestore.Exclude

/*
 * VERİ MODELLERİ (Firestore koleksiyonlarının Kotlin karşılıkları)
 *
 * İsterlerdeki "e-ticaret" kavramlarının halı saha karşılığı:
 *   Ürün      -> Pitch (halı saha)
 *   Stok      -> Sahanın o gün açık olan saat dilimleri (openHour..closeHour)
 *   Sepet     -> CartItem (seçilen saha + tarih + saat)
 *   Sipariş   -> Order (bir veya birden çok saatlik rezervasyon talebi)
 *
 * Firestore, toObject() ile dönüşüm yaparken boş (parametresiz) yapıcı ister;
 * bu yüzden tüm alanlara varsayılan değer verildi.
 */

object Roles {
    const val ADMIN = "admin"
    const val USER = "user"
}

/** users/{uid} */
data class AppUser(
    val uid: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val role: String = Roles.USER,
    val active: Boolean = true,   // Kullanıcının KENDİ pasifleştirmesi (geçici devre dışı)
    val frozen: Boolean = false,  // Admin tarafından dondurulma
    val createdAt: Long = 0L
) {
    // @get:Exclude -> bu hesaplanan alan veritabanına yazılmaz
    @get:Exclude
    val isAdmin: Boolean get() = role == Roles.ADMIN
}

/** pitches/{pitchId} — isterlerdeki "Ürün" */
data class Pitch(
    val id: String = "",
    val name: String = "",            // ürün adı
    val description: String = "",    // ürün açıklaması
    val capacity: Int = 14,           // isterdeki "adet": sahanın oyuncu kapasitesi (7v7 = 14)
    val pricePerHour: Double = 0.0,   // ürün fiyatı (saatlik)
    val address: String = "",
    val latitude: Double = 40.7656,
    val longitude: Double = 29.9408,
    val openHour: Int = 10,           // ilk saat dilimi 10:00-11:00
    val closeHour: Int = 24,          // son saat dilimi 23:00-24:00
    val active: Boolean = true,       // satışta mı?
    val photos: List<String> = emptyList(), // Base64 JPEG fotoğraflar
    val createdAt: Long = 0L
) {
    /** Günlük satılabilir saat sayısı = "stok" */
    @get:Exclude
    val slotCount: Int get() = (closeHour - openHour).coerceAtLeast(0)

    /** Saat dilimlerinin başlangıç saatleri: 10, 11, 12 ... 23 */
    @get:Exclude
    val hours: List<Int> get() = (openHour until closeHour).toList()
}

/** Bir saat diliminin benzersiz anahtarı. Aynı anahtar = aynı saha, aynı gün, aynı saat. */
fun slotKey(pitchId: String, date: String, hour: Int) = "${pitchId}_${date}_$hour"

/** users/{uid}/cart/{slotKey} — Sepet */
data class CartItem(
    val pitchId: String = "",
    val pitchName: String = "",
    val date: String = "",     // yyyy-MM-dd
    val hour: Int = 0,         // 11 => 11:00-12:00
    val price: Double = 0.0,
    val addedAt: Long = 0L
) {
    @get:Exclude
    val key: String get() = slotKey(pitchId, date, hour)
}

object OrderStatus {
    const val PENDING = "PENDING"       // Onay bekliyor
    const val APPROVED = "APPROVED"     // Admin onayladı
    const val REJECTED = "REJECTED"     // Admin reddetti (saatler boşa çıkar)
    const val CANCELLED = "CANCELLED"   // Kullanıcı iptal etti (saatler boşa çıkar)
}

data class OrderItem(
    val pitchId: String = "",
    val pitchName: String = "",
    val date: String = "",
    val hour: Int = 0,
    val price: Double = 0.0
)

/** orders/{orderId} — Sipariş (rezervasyon talebi) */
data class Order(
    val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val items: List<OrderItem> = emptyList(),
    val total: Double = 0.0,
    val status: String = OrderStatus.PENDING,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

/**
 * slots/{slotKey} — Saat kilidi.
 * Bir saat rezerve edildiğinde bu koleksiyona, anahtarı slotKey olan bir belge yazılır.
 * Belge varsa o saat DOLU'dur ve arayüzde tıklanamaz. Aynı saat iki kez satılamaz,
 * çünkü aynı ID'li belge ikinci kez oluşturulamaz (transaction + güvenlik kuralı).
 */
data class SlotLock(
    val pitchId: String = "",
    val date: String = "",
    val hour: Int = 0,
    val orderId: String = "",
    val userId: String = "",
    val createdAt: Long = 0L
)
