package com.halisaha.app.data.repository

import com.google.firebase.Firebase
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.auth
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.model.Roles
import com.halisaha.app.util.AppException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

sealed interface LoginResult {
    data class Success(val user: AppUser) : LoginResult
    /** Kullanıcı hesabını kendisi pasifleştirmiş: yeniden aktifleştirme sorulur */
    data class Deactivated(val user: AppUser) : LoginResult
}

/**
 * KULLANICI YÖNETİMİ (İster 2.1)
 * Kimlik doğrulama Firebase Authentication ile, profil bilgileri (ad, rol, durum)
 * Firestore "users" koleksiyonunda tutulur. Şifreler asla bizim veritabanımıza yazılmaz.
 */
object AuthRepository {
    private val auth get() = Firebase.auth

    val isLoggedIn: Boolean get() = auth.currentUser != null
    val uid: String? get() = auth.currentUser?.uid

    /** Kayıt: e-posta + ad-soyad + şifre. Yeni kayıtlar her zaman "user" rolündedir. */
    suspend fun register(fullName: String, email: String, password: String): AppUser {
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val fbUser = result.user ?: throw AppException("Kayıt başarısız.")
        val user = AppUser(
            uid = fbUser.uid,
            fullName = fullName,
            email = email,
            role = Roles.USER,
            createdAt = System.currentTimeMillis()
        )
        Fs.users.document(fbUser.uid).set(user).await()
        return user
    }

    /** Giriş: e-posta + şifre, ardından hesap durumu (silinmiş/dondurulmuş/pasif) kontrolü. */
    suspend fun login(email: String, password: String): LoginResult {
        auth.signInWithEmailAndPassword(email, password).await()
        val user = fetchCheckedUser()
        return if (!user.active) LoginResult.Deactivated(user) else LoginResult.Success(user)
    }

    /**
     * Oturumdaki kullanıcının profilini okur.
     *  - Profil belgesi yoksa: admin hesabı silmiştir -> çıkış
     *  - frozen = true ise: admin dondurmuştur -> çıkış
     *  - E-posta doğrulanarak değiştirildiyse Firestore'daki e-postayı da günceller
     */
    suspend fun fetchCheckedUser(): AppUser {
        val fbUser = auth.currentUser ?: throw AppException("Oturum bulunamadı.")
        runCatching { fbUser.reload().await() }
        val snapshot = Fs.users.document(fbUser.uid).get().await()
        val user = snapshot.toObject(AppUser::class.java)
        if (user == null) {
            auth.signOut()
            throw AppException("Bu hesap yönetici tarafından silinmiş.")
        }
        if (user.frozen) {
            auth.signOut()
            throw AppException("Hesabınız yönetici tarafından donduruldu. Lütfen işletmeyle iletişime geçin.")
        }
        val authEmail = auth.currentUser?.email
        if (authEmail != null && authEmail != user.email) {
            Fs.users.document(user.uid).update("email", authEmail).await()
            return user.copy(email = authEmail)
        }
        return user
    }

    /** Profil belgesini canlı dinler (admin dondurursa / silerse anında çıkış yapılır). */
    fun observeUser(uid: String): Flow<AppUser?> =
        Fs.users.document(uid).asFlow().map { it.toObject(AppUser::class.java) }

    /** Pasif hesabı yeniden aktifleştirir. */
    suspend fun reactivate(): AppUser {
        val id = uid ?: throw AppException("Oturum bulunamadı.")
        Fs.users.document(id).update("active", true).await()
        return fetchCheckedUser()
    }

    /** Şifre sıfırlama: Firebase, kullanıcının e-postasına güvenli bir bağlantı gönderir. */
    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email).await()
    }

    /** Hassas işlemlerden önce mevcut şifre ile yeniden doğrulama (güvenlik). */
    private suspend fun reauthenticate(currentPassword: String) {
        val user = auth.currentUser ?: throw AppException("Oturum bulunamadı.")
        val credential = EmailAuthProvider.getCredential(user.email ?: "", currentPassword)
        try {
            user.reauthenticate(credential).await()
        } catch (e: Exception) {
            throw AppException("Mevcut şifreniz hatalı.")
        }
    }

    suspend fun changePassword(currentPassword: String, newPassword: String) {
        reauthenticate(currentPassword)
        auth.currentUser!!.updatePassword(newPassword).await()
    }

    /**
     * E-posta değiştirme: yeni adrese doğrulama bağlantısı gönderilir.
     * Kullanıcı bağlantıya tıklayınca e-posta değişir (sahte adres girilmesini önler).
     */
    suspend fun changeEmail(currentPassword: String, newEmail: String) {
        reauthenticate(currentPassword)
        auth.currentUser!!.verifyBeforeUpdateEmail(newEmail).await()
    }

    suspend fun updateProfile(fullName: String, phone: String) {
        val id = uid ?: throw AppException("Oturum bulunamadı.")
        Fs.users.document(id).update(mapOf<String, Any>("fullName" to fullName, "phone" to phone)).await()
    }

    /** Üyeliği pasifleştirme: active=false yapılır ve çıkış yapılır. */
    suspend fun deactivateSelf() {
        val id = uid ?: throw AppException("Oturum bulunamadı.")
        Fs.users.document(id).update("active", false).await()
        auth.signOut()
    }

    fun logout() = auth.signOut()
}
