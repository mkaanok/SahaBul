package com.halisaha.app.data.repository

import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Transaction
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.model.CartItem
import com.halisaha.app.data.model.Order
import com.halisaha.app.data.model.OrderItem
import com.halisaha.app.data.model.OrderStatus
import com.halisaha.app.data.model.Pitch
import com.halisaha.app.data.model.SlotLock
import com.halisaha.app.data.model.slotKey
import com.halisaha.app.util.AppException
import com.halisaha.app.util.DateUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

// =====================================================================
//  ADMIN - KULLANICI YÖNETİMİ (İster 2.2.1)
// =====================================================================
object UserRepository {
    /** Tüm kullanıcıları görüntüleme (canlı) */
    fun observeAll(): Flow<List<AppUser>> = Fs.users.asFlow().map { snap ->
        snap.toObjects(AppUser::class.java).sortedBy { it.fullName.lowercase() }
    }

    /** Kullanıcı bilgilerini güncelleme */
    suspend fun update(uid: String, fullName: String, phone: String, role: String) {
        Fs.users.document(uid).update(
            mapOf<String, Any>("fullName" to fullName, "phone" to phone, "role" to role)
        ).await()
    }

    /** Hesabı dondurma / çözme */
    suspend fun setFrozen(uid: String, frozen: Boolean) {
        Fs.users.document(uid).update("frozen", frozen).await()
    }

    /**
     * Kullanıcı hesabını silme: profil belgesi ve sepeti silinir.
     * Not: Firebase Auth kaydını yalnızca sunucu tarafı (Admin SDK) silebilir.
     * Profil belgesi olmayan biri giriş yapmaya çalışırsa AuthRepository onu engeller.
     */
    suspend fun delete(uid: String) {
        val cart = Fs.cart(uid).get().await()
        val batch = Fs.db.batch()
        cart.documents.forEach { batch.delete(it.reference) }
        batch.delete(Fs.users.document(uid))
        batch.commit().await()
    }
}

// =====================================================================
//  ADMIN - ÜRÜN (SAHA) YÖNETİMİ (İster 2.2.1) + USER ürün görüntüleme (2.2.2)
// =====================================================================
object PitchRepository {
    private const val MAX_PHOTO_CHARS = 900_000 // Firestore belge limiti 1 MB

    fun observeAll(): Flow<List<Pitch>> = Fs.pitches.asFlow().map { snap ->
        snap.toObjects(Pitch::class.java).sortedBy { it.name }
    }

    /** Kullanıcılar sadece satışta olan sahaları görür */
    fun observeActive(): Flow<List<Pitch>> = Fs.pitches.whereEqualTo("active", true).asFlow().map { snap ->
        snap.toObjects(Pitch::class.java).sortedBy { it.name }
    }

    fun observe(id: String): Flow<Pitch?> = Fs.pitches.document(id).asFlow().map { it.toObject(Pitch::class.java) }

    suspend fun get(id: String): Pitch? = Fs.pitches.document(id).get().await().toObject(Pitch::class.java)

    /** STOK KONTROLÜ: açık saati olmayan veya fiyatsız saha satışa sunulamaz. */
    fun checkSellable(p: Pitch) {
        if (p.slotCount <= 0) throw AppException("Açık saat aralığı olmayan saha satışa sunulamaz (stok = 0).")
        if (p.pricePerHour <= 0) throw AppException("Fiyatı olmayan saha satışa sunulamaz.")
    }

    /** Ekleme (id boşsa) veya güncelleme. Geriye belge ID'sini döner. */
    suspend fun save(pitch: Pitch): String {
        if (pitch.name.isBlank()) throw AppException("Saha adı boş olamaz.")
        if (pitch.capacity <= 0) throw AppException("Kapasite 0'dan büyük olmalı.")
        if (pitch.openHour !in 0..23 || pitch.closeHour !in 1..24) throw AppException("Saatler 0-24 arasında olmalı.")
        if (pitch.photos.sumOf { it.length } > MAX_PHOTO_CHARS) throw AppException("Fotoğrafların toplam boyutu çok büyük, birini silin.")
        if (pitch.active) checkSellable(pitch)

        val ref = if (pitch.id.isBlank()) Fs.pitches.document() else Fs.pitches.document(pitch.id)
        val toSave = pitch.copy(
            id = ref.id,
            createdAt = if (pitch.createdAt == 0L) System.currentTimeMillis() else pitch.createdAt
        )
        ref.set(toSave).await()
        return ref.id
    }

    /** Satışa sunma / satıştan kaldırma */
    suspend fun setActive(pitch: Pitch, active: Boolean) {
        if (active) checkSellable(pitch)
        Fs.pitches.document(pitch.id).update("active", active).await()
    }

    suspend fun delete(id: String) {
        Fs.pitches.document(id).delete().await()
    }
}

// =====================================================================
//  SEPET (İster 2.2.2 - Alışveriş işlemleri)
// =====================================================================
object CartRepository {
    fun observe(uid: String): Flow<List<CartItem>> = Fs.cart(uid).asFlow().map { snap ->
        snap.toObjects(CartItem::class.java).sortedWith(compareBy({ it.date }, { it.pitchName }, { it.hour }))
    }

    /** Sepete ekle (belge ID'si = slotKey olduğu için aynı saat iki kez eklenemez) */
    suspend fun add(uid: String, item: CartItem) {
        Fs.cart(uid).document(item.key).set(item).await()
    }

    /** Sepetten çıkar */
    suspend fun remove(uid: String, key: String) {
        Fs.cart(uid).document(key).delete().await()
    }
}

sealed interface CheckoutResult {
    data class Success(val orderId: String) : CheckoutResult
    /** Ödeme anında başka biri tarafından alınmış saatler */
    data class Conflict(val items: List<CartItem>) : CheckoutResult
}

// =====================================================================
//  REZERVASYON / SİPARİŞ (İster 2.2.1 Sipariş takibi + 2.2.2 Sipariş verme)
// =====================================================================
object ReservationRepository {

    /** Bir sahanın seçilen gündeki DOLU saatleri (canlı). Arayüzde bu saatler tıklanamaz. */
    fun observeTakenHours(pitchId: String, date: String): Flow<Set<Int>> =
        Fs.slots.whereEqualTo("pitchId", pitchId).whereEqualTo("date", date).asFlow().map { snap ->
            snap.documents.mapNotNull { it.getLong("hour")?.toInt() }.toSet()
        }

    fun observeUserOrders(uid: String): Flow<List<Order>> =
        Fs.orders.whereEqualTo("userId", uid).asFlow().map { snap ->
            snap.toObjects(Order::class.java).sortedByDescending { it.createdAt }
        }

    fun observeAllOrders(): Flow<List<Order>> =
        Fs.orders.orderBy("createdAt", Query.Direction.DESCENDING).asFlow().map { it.toObjects(Order::class.java) }

    /**
     * SİPARİŞ VERME — projenin en kritik algoritması.
     *
     * Firestore TRANSACTION içinde:
     *   1) Sepetteki her saat için slots/{slotKey} belgesi OKUNUR.
     *   2) Herhangi biri zaten varsa -> o saat az önce başkası tarafından alınmıştır,
     *      hiçbir şey yazılmaz ve çakışan saatler geri döndürülür.
     *   3) Hepsi boşsa -> saat kilitleri + sipariş belgesi yazılır, sepet temizlenir.
     *
     * Transaction "ya hep ya hiç" çalışır. İki kullanıcı aynı anda aynı saati almaya
     * çalışırsa Firestore birini otomatik yeniden dener; yeniden denemede kilit belgesini
     * görür ve çakışma döner. Böylece aynı saat ASLA iki kez satılamaz.
     */
    suspend fun checkout(user: AppUser, items: List<CartItem>): CheckoutResult {
        if (items.isEmpty()) throw AppException("Sepetiniz boş.")

        val past = items.filter { DateUtils.isPast(it.date, it.hour) }
        if (past.isNotEmpty()) {
            past.forEach { CartRepository.remove(user.uid, it.key) }
            throw AppException("Saati geçmiş ${past.size} seçim sepetten çıkarıldı. Lütfen tekrar kontrol edin.")
        }

        val orderRef = Fs.orders.document()
        val now = System.currentTimeMillis()

        val result = Fs.db.runTransaction(Transaction.Function<CheckoutResult> { tx ->
            // --- 1. OKUMA AŞAMASI (transaction'da tüm okumalar yazmalardan önce olmalı) ---
            val conflicts = items.filter { tx.get(Fs.slots.document(it.key)).exists() }
            if (conflicts.isNotEmpty()) return@Function CheckoutResult.Conflict(conflicts)

            // --- 2. YAZMA AŞAMASI ---
            items.forEach { item ->
                tx.set(
                    Fs.slots.document(item.key),
                    SlotLock(item.pitchId, item.date, item.hour, orderRef.id, user.uid, now)
                )
                tx.delete(Fs.cart(user.uid).document(item.key))
            }
            tx.set(
                orderRef, Order(
                    id = orderRef.id,
                    userId = user.uid,
                    userName = user.fullName,
                    userEmail = user.email,
                    items = items.map { OrderItem(it.pitchId, it.pitchName, it.date, it.hour, it.price) },
                    total = items.sumOf { it.price },
                    status = OrderStatus.PENDING,
                    createdAt = now,
                    updatedAt = now
                )
            )
            CheckoutResult.Success(orderRef.id)
        }).await()

        // Çakışan saatleri sepetten temizle ki kullanıcı başka saat seçebilsin
        if (result is CheckoutResult.Conflict) {
            result.items.forEach { CartRepository.remove(user.uid, it.key) }
        }
        return result
    }

    /** Admin: siparişe onay verme */
    suspend fun approve(orderId: String) {
        Fs.orders.document(orderId).update(
            mapOf<String, Any>("status" to OrderStatus.APPROVED, "updatedAt" to System.currentTimeMillis())
        ).await()
    }

    /** Admin: reddetme -> saatler tekrar boşa çıkar */
    suspend fun reject(order: Order) = releaseAndSetStatus(order, OrderStatus.REJECTED)

    /** Kullanıcı: bekleyen talebini iptal etme -> saatler tekrar boşa çıkar */
    suspend fun cancel(order: Order) = releaseAndSetStatus(order, OrderStatus.CANCELLED)

    private suspend fun releaseAndSetStatus(order: Order, status: String) {
        val batch = Fs.db.batch()
        batch.update(
            Fs.orders.document(order.id),
            mapOf<String, Any>("status" to status, "updatedAt" to System.currentTimeMillis())
        )
        order.items.forEach { batch.delete(Fs.slots.document(slotKey(it.pitchId, it.date, it.hour))) }
        batch.commit().await()
    }
}
