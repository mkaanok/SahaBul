package com.halisaha.app.data.repository

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.model.Order
import com.halisaha.app.data.model.OrderItem
import com.halisaha.app.data.model.OrderStatus
import com.halisaha.app.data.model.Pitch
import com.halisaha.app.data.model.Roles
import com.halisaha.app.data.model.SlotLock
import com.halisaha.app.data.model.slotKey
import com.halisaha.app.util.DateUtils
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/**
 * VERİTABANI YEDEĞİ (İster 2.3 - Github paylaşımı / teslim maddesi 2)
 * Tüm koleksiyonları Firestore'un belge yapısını koruyarak JSON'a aktarır:
 * { "users": { "<docId>": {...alanlar} }, "pitches": {...}, ... }
 */
object BackupRepository {
    suspend fun exportJson(): String {
        val root = JSONObject()
        root.put("app", "SahaBul")
        root.put("exportedAt", DateUtils.dateTime(System.currentTimeMillis()))

        for (name in listOf("users", "pitches", "orders", "slots")) {
            val snapshot = Fs.db.collection(name).get().await()
            val collection = JSONObject()
            snapshot.documents.forEach { doc -> collection.put(doc.id, JSONObject(doc.data ?: emptyMap<String, Any>())) }
            root.put(name, collection)

            // users/{uid}/cart alt koleksiyonlarını da yedekle
            if (name == "users") {
                val carts = JSONObject()
                snapshot.documents.forEach { userDoc ->
                    val cart = Fs.cart(userDoc.id).get().await()
                    if (!cart.isEmpty) {
                        val items = JSONObject()
                        cart.documents.forEach { items.put(it.id, JSONObject(it.data ?: emptyMap<String, Any>())) }
                        carts.put(userDoc.id, items)
                    }
                }
                root.put("users_cart", carts)
            }
        }
        return root.toString(2)
    }
}

/**
 * DEMO VERİSİ (İster 2.3 - "en az 10'ar kayıt")
 * Admin panelinden tek tıkla 12 saha, 10 kullanıcı ve örnek rezervasyonlar ekler.
 * Tekrar çalıştırılırsa kayıtları çoğaltmaz (sabit ID'ler kullanılır).
 */
object SeedRepository {
    const val DEMO_PASSWORD = "Demo1234"

    private val demoPitches = listOf(
        Pitch(id = "seed_pitch_01", name = "Umuttepe Arena", description = "Kocaeli Üniversitesi kampüsüne 5 dk. Yeni nesil FIFA onaylı çim, duş ve soyunma odası, kafeterya.", capacity = 14, pricePerHour = 1400.0, address = "Umuttepe, İzmit / Kocaeli", latitude = 40.8225, longitude = 29.9213, openHour = 10, closeHour = 24),
        Pitch(id = "seed_pitch_02", name = "Yahya Kaptan Spor Kompleksi", description = "Geniş 8v8 saha, tribün, otopark. Hafta sonları turnuva düzenlenir.", capacity = 16, pricePerHour = 1600.0, address = "Yahya Kaptan Mah., İzmit / Kocaeli", latitude = 40.7699, longitude = 29.9601, openHour = 9, closeHour = 24),
        Pitch(id = "seed_pitch_03", name = "Sekapark Yeşil Saha", description = "Deniz manzaralı açık saha, LED aydınlatma, ücretsiz yelek ve top.", capacity = 14, pricePerHour = 1300.0, address = "Sekapark, İzmit / Kocaeli", latitude = 40.7627, longitude = 29.9293, openHour = 10, closeHour = 24),
        Pitch(id = "seed_pitch_04", name = "Gebze Gol Park", description = "2 adet 7v7 saha, maç kaydı (video) hizmeti, kantin.", capacity = 14, pricePerHour = 1250.0, address = "Hacı Halil Mah., Gebze / Kocaeli", latitude = 40.8027, longitude = 29.4307, openHour = 12, closeHour = 24),
        Pitch(id = "seed_pitch_05", name = "Darıca Sahil Halı Saha", description = "Sahil yolunda 6v6 saha. Akşam saatleri için erken rezervasyon önerilir.", capacity = 12, pricePerHour = 1100.0, address = "Sahil Yolu, Darıca / Kocaeli", latitude = 40.7703, longitude = 29.3800, openHour = 14, closeHour = 24),
        Pitch(id = "seed_pitch_06", name = "Gölcük Donanma Spor Tesisi", description = "Kapalı + açık saha seçeneği, sıcak duş, ücretsiz otopark.", capacity = 14, pricePerHour = 1150.0, address = "Merkez, Gölcük / Kocaeli", latitude = 40.7166, longitude = 29.8204, openHour = 10, closeHour = 23),
        Pitch(id = "seed_pitch_07", name = "Kartepe Kar Vadisi Saha", description = "Doğa içinde, temiz hava. Kışın ısıtmalı kapalı saha.", capacity = 14, pricePerHour = 1200.0, address = "Uzuntarla, Kartepe / Kocaeli", latitude = 40.7530, longitude = 30.0220, openHour = 11, closeHour = 23),
        Pitch(id = "seed_pitch_08", name = "Derince Liman Arena", description = "6v6 saha, krampon kiralama, maç sonrası çay ikramı.", capacity = 12, pricePerHour = 1050.0, address = "Çenedağ Mah., Derince / Kocaeli", latitude = 40.7558, longitude = 29.8300, openHour = 15, closeHour = 24),
        Pitch(id = "seed_pitch_09", name = "Körfez Gençlik Sahası", description = "Öğrencilere hafta içi %10 indirim. Kale arkası fileli.", capacity = 14, pricePerHour = 1000.0, address = "Kirazlıyalı, Körfez / Kocaeli", latitude = 40.7764, longitude = 29.7380, openHour = 12, closeHour = 24),
        Pitch(id = "seed_pitch_10", name = "Başiskele Göl Kenarı Saha", description = "Yeni yenilenmiş çim, aile oturma alanı, çocuk oyun parkı.", capacity = 14, pricePerHour = 1150.0, address = "Yeniköy, Başiskele / Kocaeli", latitude = 40.7150, longitude = 29.9300, openHour = 10, closeHour = 24),
        Pitch(id = "seed_pitch_11", name = "Kandıra Sahil Futbol", description = "Yaz sezonunda açık. Şu an bakımda olduğu için satışa kapalı.", capacity = 12, pricePerHour = 900.0, address = "Kefken, Kandıra / Kocaeli", latitude = 41.0700, longitude = 30.1520, openHour = 14, closeHour = 22, active = false),
        Pitch(id = "seed_pitch_12", name = "İzmit Merkez Kapalı Saha", description = "Tamamen kapalı ve ısıtmalı 5v5 saha. Yağmurlu günlerin favorisi.", capacity = 10, pricePerHour = 1500.0, address = "Kozluk, İzmit / Kocaeli", latitude = 40.7650, longitude = 29.9400, openHour = 8, closeHour = 24)
    )

    private val demoUsers = listOf(
        "Ahmet Yılmaz", "Mehmet Kaya", "Ayşe Demir", "Fatma Çelik", "Emre Şahin",
        "Zeynep Arslan", "Burak Doğan", "Elif Koç", "Can Aydın", "Selin Öztürk"
    )

    suspend fun seedAll(context: Context): String {
        val pitches = seedPitches()
        val users = seedUsers(context)
        val orders = seedOrders(users)
        return "$pitches saha, ${users.size} kullanıcı ve $orders örnek rezervasyon yüklendi. Demo şifre: $DEMO_PASSWORD"
    }

    private suspend fun seedPitches(): Int {
        val batch = Fs.db.batch()
        val now = System.currentTimeMillis()
        demoPitches.forEach { batch.set(Fs.pitches.document(it.id), it.copy(createdAt = now)) }
        batch.commit().await()
        return demoPitches.size
    }

    /**
     * Kullanıcı oluşturmak normalde mevcut oturumu değiştirir (admin çıkış yapmış olur).
     * Bunu önlemek için İKİNCİ bir FirebaseApp örneği açılır ve kullanıcılar onunla oluşturulur.
     */
    private suspend fun seedUsers(context: Context): List<AppUser> {
        val appName = "seeder"
        val secondaryApp = FirebaseApp.getApps(context).firstOrNull { it.name == appName }
            ?: FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, appName)
        val secondaryAuth = FirebaseAuth.getInstance(secondaryApp)

        val created = mutableListOf<AppUser>()
        demoUsers.forEachIndexed { i, fullName ->
            val email = "demo%02d@sahabul-demo.com".format(i + 1)
            val uid = try {
                secondaryAuth.createUserWithEmailAndPassword(email, DEMO_PASSWORD).await().user!!.uid
            } catch (e: FirebaseAuthUserCollisionException) {
                secondaryAuth.signInWithEmailAndPassword(email, DEMO_PASSWORD).await().user!!.uid
            }
            secondaryAuth.signOut()

            val ref = Fs.users.document(uid)
            val existing = ref.get().await().toObject(AppUser::class.java)
            val user = existing ?: AppUser(
                uid = uid, fullName = fullName, email = email,
                phone = "0532 000 00 %02d".format(i + 1), role = Roles.USER,
                createdAt = System.currentTimeMillis()
            )
            if (existing == null) ref.set(user).await() // admin değişikliklerini ezme
            created += user
        }
        return created
    }

    /** Yarın ve öbür gün için birkaç ONAYLI rezervasyon: saha ekranında "Dolu" saatler görünsün. */
    private suspend fun seedOrders(users: List<AppUser>): Int {
        var count = 0
        val activePitches = demoPitches.filter { it.active }
        users.take(8).forEachIndexed { i, user ->
            val pitch = activePitches[i % activePitches.size]
            val date = DateUtils.today().plusDays(1L + i % 2).toString()
            val hour = (18 + i % 5).coerceIn(pitch.openHour, pitch.closeHour - 1)
            val key = slotKey(pitch.id, date, hour)
            if (Fs.slots.document(key).get().await().exists()) return@forEachIndexed

            val orderRef = Fs.orders.document()
            val now = System.currentTimeMillis()
            val batch = Fs.db.batch()
            batch.set(Fs.slots.document(key), SlotLock(pitch.id, date, hour, orderRef.id, user.uid, now))
            batch.set(
                orderRef, Order(
                    id = orderRef.id, userId = user.uid, userName = user.fullName, userEmail = user.email,
                    items = listOf(OrderItem(pitch.id, pitch.name, date, hour, pitch.pricePerHour)),
                    total = pitch.pricePerHour,
                    status = if (i % 3 == 0) OrderStatus.PENDING else OrderStatus.APPROVED,
                    createdAt = now, updatedAt = now
                )
            )
            batch.commit().await()
            count++
        }
        return count
    }
}
