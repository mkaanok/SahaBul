package com.halisaha.app.ui.auth

import android.util.Patterns
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.repository.AuthRepository
import com.halisaha.app.data.repository.LoginResult
import com.halisaha.app.ui.SessionViewModel
import com.halisaha.app.ui.components.AppTextField
import com.halisaha.app.ui.components.FormMessage
import com.halisaha.app.ui.components.LoadingButton
import com.halisaha.app.ui.theme.Grass
import com.halisaha.app.ui.theme.GrassDark
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// =====================================================================
//  VIEWMODEL: giriş, kayıt ve şifre sıfırlama iş mantığı
// =====================================================================
class AuthViewModel : ViewModel() {
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var info by mutableStateOf<String?>(null); private set
    var deactivatedUser by mutableStateOf<AppUser?>(null); private set

    private fun isEmail(s: String) = Patterns.EMAIL_ADDRESS.matcher(s).matches()

    /** Ortak çalıştırıcı: yükleniyor durumunu ve hata mesajını yönetir. */
    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            loading = true; error = null; info = null
            try {
                block()
            } catch (e: Exception) {
                error = e.toUserMessage()
            } finally {
                loading = false
            }
        }
    }

    fun login(email: String, password: String, onSuccess: (AppUser) -> Unit) {
        val mail = email.trim()
        if (!isEmail(mail)) { error = "Geçerli bir e-posta girin."; return }
        if (password.length < 6) { error = "Şifre en az 6 karakter olmalı."; return }
        launchAction {
            when (val result = AuthRepository.login(mail, password)) {
                is LoginResult.Success -> onSuccess(result.user)
                is LoginResult.Deactivated -> deactivatedUser = result.user
            }
        }
    }

    fun reactivate(onSuccess: (AppUser) -> Unit) = launchAction {
        val user = AuthRepository.reactivate()
        deactivatedUser = null
        onSuccess(user)
    }

    fun cancelReactivation() {
        AuthRepository.logout()
        deactivatedUser = null
        info = "Hesabınız pasif durumda kalmaya devam ediyor."
    }

    fun register(fullName: String, email: String, password: String, confirm: String, onSuccess: (AppUser) -> Unit) {
        val mail = email.trim()
        when {
            fullName.trim().length < 3 || !fullName.trim().contains(' ') -> { error = "Lütfen adınızı ve soyadınızı girin."; return }
            !isEmail(mail) -> { error = "Geçerli bir e-posta girin."; return }
            password.length < 6 -> { error = "Şifre en az 6 karakter olmalı."; return }
            password != confirm -> { error = "Şifreler eşleşmiyor."; return }
        }
        launchAction { onSuccess(AuthRepository.register(fullName.trim(), mail, password)) }
    }

    fun sendReset(email: String) {
        val mail = email.trim()
        if (!isEmail(mail)) { error = "Geçerli bir e-posta girin."; return }
        launchAction {
            AuthRepository.sendPasswordReset(mail)
            info = "Şifre sıfırlama bağlantısı $mail adresine gönderildi. Gelen kutunuzu ve spam klasörünü kontrol edin."
        }
    }
}

// =====================================================================
//  EKRAN 1: SPLASH (açılış) — önceki oturumu geri yükler
// =====================================================================
@Composable
fun SplashScreen(session: SessionViewModel, onDone: (AppUser?) -> Unit) {
    LaunchedEffect(Unit) {
        delay(800)
        onDone(session.restore())
    }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(GrassDark, Grass))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("⚽", fontSize = 80.sp)
            Text("SahaBul", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
            Text("Halı sahanı saniyeler içinde kirala", color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.height(32.dp))
            CircularProgressIndicator(color = Color.White)
        }
    }
}

/** Giriş/kayıt ekranlarının ortak düzeni: yeşil başlık + beyaz kart */
@Composable
private fun AuthLayout(
    title: String,
    subtitle: String,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .imePadding()
    ) {
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(GrassDark, Grass)))
                .statusBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 56.dp)
        ) {
            Column {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = Color.White)
                    }
                } else Spacer(Modifier.height(24.dp))
                Text("⚽ SahaBul", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                Text(title, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color.White.copy(alpha = 0.85f))
            }
        }
        Card(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).offset(y = (-32).dp),
            shape = RoundedCornerShape(20.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

// =====================================================================
//  EKRAN 2: GİRİŞ
// =====================================================================
@Composable
fun LoginScreen(
    onLoggedIn: (AppUser) -> Unit,
    onRegister: () -> Unit,
    onForgot: () -> Unit,
    vm: AuthViewModel = viewModel()
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    AuthLayout(title = "Hoş geldin!", subtitle = "Saha kiralamak için giriş yap") {
        AppTextField(email, { email = it }, "E-posta", leadingIcon = Icons.Default.Email, keyboardType = KeyboardType.Email)
        AppTextField(password, { password = it }, "Şifre", leadingIcon = Icons.Default.Lock, isPassword = true)
        TextButton(onClick = onForgot, modifier = Modifier.align(Alignment.End)) { Text("Şifremi unuttum") }
        vm.error?.let { FormMessage(it, isError = true) }
        vm.info?.let { FormMessage(it, isError = false) }
        LoadingButton("Giriş Yap", vm.loading, onClick = { vm.login(email, password, onLoggedIn) })
        TextButton(onClick = onRegister, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Hesabın yok mu? Kayıt ol")
        }
    }

    // Pasif hesap ile giriş yapılırsa yeniden aktifleştirme sorusu
    vm.deactivatedUser?.let { user ->
        AlertDialog(
            onDismissRequest = vm::cancelReactivation,
            title = { Text("Hesabınız pasif") },
            text = { Text("Merhaba ${user.fullName}, hesabınızı daha önce pasifleştirmiştiniz. Yeniden aktifleştirmek ister misiniz?") },
            confirmButton = { TextButton(onClick = { vm.reactivate(onLoggedIn) }) { Text("Aktifleştir") } },
            dismissButton = { TextButton(onClick = vm::cancelReactivation) { Text("Vazgeç") } }
        )
    }
}

// =====================================================================
//  EKRAN 3: KAYIT (e-posta, ad-soyad, şifre)
// =====================================================================
@Composable
fun RegisterScreen(onRegistered: (AppUser) -> Unit, onBack: () -> Unit, vm: AuthViewModel = viewModel()) {
    var fullName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }

    AuthLayout(title = "Kayıt Ol", subtitle = "Birkaç saniyede hesabını oluştur", onBack = onBack) {
        AppTextField(fullName, { fullName = it }, "Ad Soyad", leadingIcon = Icons.Default.Person)
        AppTextField(email, { email = it }, "E-posta", leadingIcon = Icons.Default.Email, keyboardType = KeyboardType.Email)
        AppTextField(password, { password = it }, "Şifre (en az 6 karakter)", leadingIcon = Icons.Default.Lock, isPassword = true)
        AppTextField(confirm, { confirm = it }, "Şifre (tekrar)", leadingIcon = Icons.Default.Lock, isPassword = true)
        vm.error?.let { FormMessage(it, isError = true) }
        LoadingButton("Kayıt Ol", vm.loading, onClick = { vm.register(fullName, email, password, confirm, onRegistered) })
    }
}

// =====================================================================
//  EKRAN 4: ŞİFREMİ UNUTTUM (e-posta ile güvenli sıfırlama)
// =====================================================================
@Composable
fun ForgotPasswordScreen(onBack: () -> Unit, vm: AuthViewModel = viewModel()) {
    var email by rememberSaveable { mutableStateOf("") }
    AuthLayout(title = "Şifre Sıfırlama", subtitle = "E-postana sıfırlama bağlantısı gönderelim", onBack = onBack) {
        AppTextField(email, { email = it }, "E-posta", leadingIcon = Icons.Default.Email, keyboardType = KeyboardType.Email)
        vm.error?.let { FormMessage(it, isError = true) }
        vm.info?.let { FormMessage(it, isError = false) }
        LoadingButton("Bağlantı Gönder", vm.loading, onClick = { vm.sendReset(email) })
    }
}
