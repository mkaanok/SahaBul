package com.halisaha.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.repository.AuthRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Uygulama genelinde oturum durumu (Activity ömrü boyunca yaşar).
 * Giriş yapan kullanıcının profilini canlı dinler; admin hesabı dondurur veya
 * silerse kullanıcı anında oturumdan atılır. Rol (admin/user) buradan okunur.
 */
class SessionViewModel : ViewModel() {
    private val _user = MutableStateFlow<AppUser?>(null)
    val user: StateFlow<AppUser?> = _user.asStateFlow()

    private val _forcedLogoutMessage = MutableStateFlow<String?>(null)
    val forcedLogoutMessage: StateFlow<String?> = _forcedLogoutMessage.asStateFlow()

    private var watchJob: Job? = null

    fun onLoggedIn(user: AppUser) {
        _user.value = user
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            AuthRepository.observeUser(user.uid)
                .catch { /* çıkışta dinleyici yetki hatası verir; yok sayılır */ }
                .collect { updated ->
                    when {
                        updated == null -> forceLogout("Hesabınız yönetici tarafından silindi.")
                        updated.frozen -> forceLogout("Hesabınız yönetici tarafından donduruldu.")
                        else -> _user.value = updated
                    }
                }
        }
    }

    /** Uygulama açılışında önceki oturumu geri yükler. */
    suspend fun restore(): AppUser? {
        if (!AuthRepository.isLoggedIn) return null
        val user = runCatching { AuthRepository.fetchCheckedUser() }.getOrNull() ?: return null
        if (!user.active) {
            AuthRepository.logout(); return null
        }
        onLoggedIn(user)
        return user
    }

    private fun forceLogout(message: String) {
        _forcedLogoutMessage.value = message
        logout()
    }

    fun consumeForcedLogout() {
        _forcedLogoutMessage.value = null
    }

    fun logout() {
        watchJob?.cancel()
        AuthRepository.logout()
        _user.value = null
    }
}
