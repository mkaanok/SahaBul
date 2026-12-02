# ⚽ SahaBul — Halı Saha Rezervasyon Uygulaması

**TBL223 Mobil Uygulama Geliştirme** dersi projesi. Halı saha işletmeleri için saatlik rezervasyon uygulaması.
Kullanıcı bir saha ve gün seçer; **11:00-12:00, 12:00-13:00 …** gibi saat dilimlerini görür.
**Dolu saatler gri görünür ve tıklanamaz.** Boş saatler sepete eklenir, sipariş (rezervasyon talebi) verilir, işletme (admin) onaylar.

| | |
|---|---|
| Dil / IDE | Kotlin, Android Studio |
| Arayüz | Jetpack Compose + Material 3 |
| Mimari | MVVM (Ekran → ViewModel → Repository → Firebase/API) |
| Veritabanı | Firebase **Cloud Firestore** (NoSQL) |
| Kimlik doğrulama | Firebase Authentication (e-posta/şifre) |
| Web API'ler | Open-Meteo (hava durumu), Frankfurter (döviz), Nager.Date (resmi tatiller) |
| Sensör | GPS (en yakın saha, saha konumu girme) |
| Min / Hedef SDK | 26 (Android 8.0) / 36 |

---

## 1. Kurulum (ilk çalıştırma)

1. **Firebase projesi oluştur:** <https://console.firebase.google.com> → *Add project*.
2. **Android uygulaması ekle:** paket adı `com.halisaha.app`. İndirilen **`google-services.json`** dosyasını `app/` klasörüne koy.
3. **Authentication** → *Sign-in method* → **Email/Password**'ü etkinleştir.
4. **Firestore Database** → *Create database* (bölge: `europe-west`). *Rules* sekmesine [`firestore.rules`](firestore.rules) içeriğini yapıştırıp **Publish**.
5. Projeyi Android Studio ile aç, *Sync* et ve çalıştır (▶).
6. Uygulamadan **kendine bir hesap aç** (Kayıt Ol).
7. **İlk admini ata:** Firebase Console → Firestore → `users` → kendi belgen → `role` alanını `user` yerine **`admin`** yap.
8. Uygulamada çıkış yapıp tekrar gir → Admin paneli açılır. **Profil → Yönetici Araçları → Demo Verilerini Yükle** ile
   12 saha + 10 kullanıcı + örnek rezervasyonlar yüklenir (demo kullanıcı şifresi: `Demo1234`, e-postalar `demo01@sahabul-demo.com` … `demo10@…`).

> Fotoğraflar Firebase Storage yerine (ücretli Blaze plan gerektiriyor) küçültülüp **Base64** olarak doğrudan Firestore belgesinde saklanır; proje ücretsiz Spark planında çalışır.

---

## 2. İsterlerin Karşılanması

### 2.1 Temel Kullanıcı Yönetimi
| İster | Nerede / Nasıl |
|---|---|
| Kayıt (e-posta, ad-soyad, şifre) | `RegisterScreen` → `AuthRepository.register()` |
| Giriş (e-posta, şifre) | `LoginScreen` → `AuthRepository.login()` |
| E-posta değiştirme | Profil → *E-posta Değiştir*: mevcut şifreyle yeniden doğrulama + `verifyBeforeUpdateEmail` (yeni adrese doğrulama bağlantısı) |
| Şifre sıfırlama (e-posta doğrulamalı) | *Şifremi unuttum* ekranı ve Profil → `sendPasswordResetEmail` |
| Ad-soyad güncelleme | Profil → *Kişisel Bilgiler* |
| Üyeliği pasifleştirme | Profil → *Hesabımı Pasifleştir* (`active=false`). Tekrar girişte "yeniden aktifleştir?" sorulur |

### 2.2 Rol Tabanlı Erişim (Admin / User)
Rol, `users/{uid}.role` alanındadır. Girişte rolüne göre farklı alt menü açılır (`AppNavHost`), ayrıca
[`firestore.rules`](firestore.rules) aynı kuralları **sunucu tarafında** zorlar.

| Admin yetkisi | Ekran |
|---|---|
| Ürün (saha) ekleme / güncelleme / silme (ad, açıklama, **adet = kapasite**, fiyat) | Sahalar → `PitchEditScreen` |
| Fotoğraf ekleme / değiştirme / silme | `PitchEditScreen` fotoğraf bölümü (en fazla 5) |
| Satışa sunma / kaldırma **(stok kontrolü ile)** | Saha listesindeki anahtar. Stok = günlük açık saat sayısı; stok 0 veya fiyat 0 ise satışa sunulamaz (`PitchRepository.checkSellable`) |
| Tüm kullanıcıları görüntüleme, güncelleme, silme, dondurma | Kullanıcılar → `AdminUsersScreen` (dondurulan kullanıcı anında oturumdan atılır) |
| Tüm siparişleri görüntüleme, onay verme | Rezervasyonlar → `AdminOrdersScreen` (onayla / reddet, filtre, ciro özeti) |
| Kendi profilini görüntüleme/güncelleme, şifre sıfırlama | Profil (ortak ekran) |

| User yetkisi | Ekran |
|---|---|
| Profil görüntüleme / güncelleme (e-posta, şifre, ad-soyad), şifre sıfırlama | Profil |
| Tüm ürünleri listeleme, detay görme | Sahalar (`HomeScreen`) → `PitchDetailScreen` |
| Sepete ekleme / çıkarma | Saha detayında boş saate dokun (ekle) / tekrar dokun (çıkar); Sepet ekranında çöp kutusu |
| Sepet toplamını görme | `CartScreen` (TL + USD/EUR karşılığı) |
| Sipariş verme | *Rezervasyon Talebi Gönder* → `ReservationRepository.checkout()` |

### 2.3 Teknik Gereksinimler
| İster | Karşılık |
|---|---|
| ≥ 2 Web API, ≥ 2 farklı ekranda | **3 API:** Open-Meteo → Ana ekran (anlık hava) + Saha detayı (her saat diliminde hava tahmini); Frankfurter → Sepet (döviz karşılığı); Nager.Date → Saha detayı (tarih seçicide resmi tatiller 🎉) |
| ≥ 7 ekran | **13 ekran** (aşağıda) |
| Firestore + tam CRUD | Saha, kullanıcı, sepet, sipariş için ekleme/okuma/güncelleme/silme |
| ERD | Aşağıda (Bölüm 4) |
| ≥ 10'ar kayıt | Demo veri: 12 saha + 10 kullanıcı (+ örnek siparişler) |
| Sensör (opsiyonel) | **GPS:** en yakın sahaya göre sıralama + km mesafe; admin saha eklerken konumu GPS'ten alabilir |
| Veritabanı yedeği | Profil → *Veritabanı Yedeği Al (JSON)*: tüm koleksiyonlar Firestore belge yapısıyla JSON'a aktarılır |
| Play Store hazırlığı | `release` derlemesinde R8 küçültme/gizleme, `targetSdk 36`, uyarlanabilir ikon, imzalama talimatı (Bölüm 6) |

### Ekran Listesi (13)
1. Splash (açılış, oturum geri yükleme) 2. Giriş 3. Kayıt 4. Şifremi Unuttum
5. Sahalar (liste + hava durumu + GPS) 6. Saha Detayı (tarih + **saat seçimi**) 7. Sepet 8. Rezervasyonlarım 9. Profil
10. Admin: Rezervasyon Yönetimi 11. Admin: Saha Yönetimi 12. Admin: Saha Ekle/Düzenle 13. Admin: Kullanıcı Yönetimi

### Ek (yenilikçi) özellikler
- **Gerçek zamanlı doluluk:** Başka biri saat aldığı anda ekranınızda o saat "DOLU" olur (Firestore snapshot listener).
- **Çifte rezervasyon imkânsız:** Transaction + güvenlik kuralı (Bölüm 5).
- Her saat diliminde **hava tahmini** (☀️ 18° %10) — yağmurlu saatleri önceden görürsünüz.
- Resmi tatil günleri tarih seçicide işaretli.
- Haritada **yol tarifi** butonu.
- Admin dondurduğu/sildiği kullanıcıyı **anında** oturumdan atar.
- Geçmiş saatler otomatik kapanır; açık/koyu tema desteği.

---

## 3. Mimari

```
app/src/main/java/com/halisaha/app/
├── MainActivity.kt              Tek Activity, Compose'u başlatır
├── data/
│   ├── model/Models.kt          AppUser, Pitch, CartItem, Order, SlotLock
│   ├── remote/Apis.kt           Retrofit arayüzleri (3 Web API)
│   └── repository/              Firebase ve API erişimi (iş mantığı)
│       ├── AuthRepository.kt    Kayıt, giriş, şifre, e-posta, pasifleştirme
│       ├── Repositories.kt      Kullanıcı, saha, sepet, rezervasyon (transaction)
│       ├── ExternalRepository   API çağrıları + önbellek
│       └── AdminToolsRepository Yedekleme (JSON) + demo veri
├── ui/
│   ├── navigation/AppNavHost.kt Rotalar + role göre alt menü
│   ├── auth/ user/ profile/ admin/   Ekranlar ve ViewModel'leri
│   └── components/Common.kt     Ortak bileşenler
└── util/Utils.kt                Tarih, para, fotoğraf, GPS, hata mesajları
```

Veri akışı: **Ekran (Composable)** kullanıcı olayını **ViewModel**'e iletir → ViewModel **Repository**'yi çağırır →
Repository Firestore/API'ye gider → sonuç `StateFlow`/Compose state ile ekrana geri akar.

---

## 4. Varlık-İlişki Diyagramı (ERD)

```mermaid
erDiagram
    USERS ||--o{ CART_ITEMS : "sepetinde"
    USERS ||--o{ ORDERS : "verir"
    ORDERS ||--|{ ORDER_ITEMS : "içerir (gömülü)"
    PITCHES ||--o{ ORDER_ITEMS : "rezerve edilir"
    PITCHES ||--o{ SLOTS : "dolu saatleri"
    ORDERS ||--|{ SLOTS : "kilitler"
    PITCHES ||--o{ CART_ITEMS : "seçilir"

    USERS {
        string uid PK
        string fullName
        string email
        string phone
        string role "admin | user"
        bool active "kullanıcı pasifleştirmesi"
        bool frozen "admin dondurması"
        long createdAt
    }
    PITCHES {
        string id PK
        string name
        string description
        int capacity "adet"
        double pricePerHour
        string address
        double latitude
        double longitude
        int openHour
        int closeHour
        bool active "satışta mı"
        string[] photos "Base64"
    }
    CART_ITEMS {
        string key PK "pitchId_date_hour"
        string pitchId FK
        string date
        int hour
        double price
    }
    ORDERS {
        string id PK
        string userId FK
        string userName
        double total
        string status "PENDING|APPROVED|REJECTED|CANCELLED"
        long createdAt
    }
    ORDER_ITEMS {
        string pitchId FK
        string date
        int hour
        double price
    }
    SLOTS {
        string key PK "pitchId_date_hour"
        string pitchId FK
        string date
        int hour
        string orderId FK
        string userId FK
    }
```

Firestore yolları: `users/{uid}`, `users/{uid}/cart/{key}`, `pitches/{id}`, `orders/{id}` (kalemler dizi olarak gömülü), `slots/{key}`.

---

## 5. Akış Diyagramı — Saat Seçimi ve Rezervasyon

```mermaid
flowchart TD
    A[Kullanıcı saha seçer] --> B[Tarih seçer]
    B --> C[slots koleksiyonu canlı dinlenir<br/>o günün DOLU saatleri gelir]
    C --> D{Her saat dilimi için}
    D -->|slots'ta var| E[DOLU - gri, tıklanamaz]
    D -->|saat geçmiş| F[Geçti - tıklanamaz]
    D -->|sepette| G[Sepette - dokununca çıkar]
    D -->|boş| H[Boş - dokununca sepete ekle]
    H --> I[Sepet: toplam TL + USD/EUR]
    I --> J[Rezervasyon Talebi Gönder]
    J --> K[[Firestore TRANSACTION]]
    K --> L{Sepetteki saatlerden biri<br/>slots'ta var mı?}
    L -->|Evet| M[Hiçbir şey yazılmaz<br/>çakışan saatler sepetten çıkarılır<br/>kullanıcı uyarılır]
    L -->|Hayır| N[Saat kilitleri + sipariş PENDING yazılır<br/>sepet temizlenir]
    N --> O{Admin kararı}
    O -->|Onayla| P[APPROVED]
    O -->|Reddet| Q[REJECTED - kilitler silinir, saatler boşalır]
    N -->|Kullanıcı iptal| R[CANCELLED - kilitler silinir]
```

**Neden aynı saat iki kez satılamaz?** Her saat diliminin `slots` koleksiyonunda sabit bir anahtarı vardır
(`pitchId_2026-11-20_19`). Sipariş transaction'ı önce bu belgeleri okur, varsa yazmaz. İki kişi aynı anda denerse
Firestore transaction'lardan birini yeniden çalıştırır ve o, kilidi görüp durur. Ek güvenlik olarak kurallarda
`slots` için `update: false` vardır, var olan bir kilidin üzerine yazılamaz.

---

## 6. Teslim Paketi ve Play Store

- **Veritabanı yedeği:** Admin → Profil → *Veritabanı Yedeği Al (JSON)* → `sahabul_yedek_YYYY-MM-DD.json`. Bu dosyayı depoya `backup/` klasörüne ekleyin.
  (Alternatif resmi yöntem: `gcloud firestore export gs://<bucket>` — Blaze plan gerektirir.)
- **İmzalı sürüm (AAB):** Android Studio → *Build → Generate Signed App Bundle / APK* → yeni keystore oluştur → `release`.
  Çıkan `app-release.aab` Play Console'a yüklenir. **Keystore dosyasını GitHub'a koymayın** (`.gitignore`'da).
- Uygulama sürümü `app/build.gradle.kts` içindeki `versionCode` / `versionName` ile yönetilir.
