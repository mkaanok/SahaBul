package com.halisaha.app.ui.profile

import android.content.Context
import android.net.Uri
import android.util.Patterns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.repository.AuthRepository
import com.halisaha.app.data.repository.BackupRepository
import com.halisaha.app.data.repository.SeedRepository
import com.halisaha.app.ui.components.*
import com.halisaha.app.ui.theme.Grass
import com.halisaha.app.ui.theme.Orange
import com.halisaha.app.util.AppException
import com.halisaha.app.util.DateUtils
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Profil yönetimi — hem User hem Admin için ortak ekran.
 * (İster 2.1 bilgi güncelleme, 2.2.1 "Kendi bilgilerini yönetme", 2.2.2 "Profil yönetimi")
 */
class ProfileViewModel : ViewModel() {
    /** O an hangi işlemin yüklendiği ("name", "email" ...). null = boşta */
    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null)

    private fun act(key: String, block: suspend () -> String) {
        viewModelScope.launch {
            busy = key
            message = try {
                block()
            } catch (e: Exception) {
                e.toUserMessage()
            } finally {
                busy = null
            }
        }
    }

    private fun isEmail(s: String) = Patterns.EMAIL_ADDRESS.matcher(s).matches()

    fun updateProfile(fullName: String, phone: String) = act("name") {
        if (fullName.isBlank()) throw AppException("Ad soyad boş olamaz.")
        AuthRepository.updateProfile(fullName.trim(), phone.trim())
        "Profil bilgilerin güncellendi."
    }

    fun changeEmail(newEmail: String, currentPassword: String) = act("email") {
        val mail = newEmail.trim()
        if (!isEmail(mail)) throw AppException("Geçerli bir e-posta girin.")
        if (currentPassword.isEmpty()) throw AppException("Güvenlik için mevcut şifreni gir.")
        AuthRepository.changeEmail(currentPassword, mail)
        "Doğrulama bağlantısı $mail adresine gönderildi. Bağlantıya tıkladıktan sonra yeni e-postanla giriş yapabilirsin."
    }

    fun changePassword(current: String, new: String, confirm: String) = act("password") {
        if (new.length < 6) throw AppException("Yeni şifre en az 6 karakter olmalı.")
        if (new != confirm) throw AppException("Yeni şifreler eşleşmiyor.")
        AuthRepository.changePassword(current, new)
        "Şifren başarıyla değiştirildi."
    }

    fun sendReset(email: String) = act("reset") {
        AuthRepository.sendPasswordReset(email)
        "Şifre sıfırlama bağlantısı $email adresine gönderildi."
    }

    fun deactivate(onDone: () -> Unit) = act("deactivate") {
        AuthRepository.deactivateSelf()
        onDone()
        "Hesabın pasifleştirildi."
    }

    fun seed(context: Context) = act("seed") { SeedRepository.seedAll(context.applicationContext) }

    /** Veritabanı yedeğini kullanıcının seçtiği dosyaya (ör. İndirilenler) JSON olarak yazar */
    fun backup(context: Context, uri: Uri) = act("backup") {
        val json = BackupRepository.exportJson()
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                ?: throw AppException("Dosya oluşturulamadı.")
        }
        "Yedek kaydedildi (${json.length / 1024} KB)."
    }
}

// =====================================================================
//  EKRAN 9: PROFİL (görüntüle, güncelle, e-posta/şifre, pasifleştir, çıkış)
// =====================================================================
@Composable
fun ProfileScreen(user: AppUser?, onLogout: () -> Unit, vm: ProfileViewModel = viewModel()) {
    val u = user ?: return
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    var fullName by rememberSaveable(u.uid) { mutableStateOf(u.fullName) }
    var phone by rememberSaveable(u.uid) { mutableStateOf(u.phone) }
    var newEmail by rememberSaveable { mutableStateOf("") }
    var emailPassword by rememberSaveable { mutableStateOf("") }
    var currentPassword by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var showDeactivate by remember { mutableStateOf(false) }

    // Sistem "dosya kaydet" penceresi (yedek dosyası için)
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.backup(context, uri)
    }

    AppScaffold(title = if (u.isAdmin) "Admin Profili" else "Profilim", snackbar = snackbar) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ----- Profil başlığı (görüntüleme) -----
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(u.fullName, 56.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(u.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(u.email, style = MaterialTheme.typography.bodyMedium)
                        if (u.phone.isNotBlank()) Text(u.phone, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                        TagChip(if (u.isAdmin) "Admin" else "Üye", if (u.isAdmin) Orange else Grass)
                    }
                }
            }

            SectionCard("Kişisel Bilgiler", Icons.Default.Badge) {
                AppTextField(fullName, { fullName = it }, "Ad Soyad", leadingIcon = Icons.Default.Person)
                AppTextField(phone, { phone = it }, "Telefon", leadingIcon = Icons.Default.Phone, keyboardType = KeyboardType.Phone)
                LoadingButton("Kaydet", vm.busy == "name", onClick = { vm.updateProfile(fullName, phone) })
            }

            SectionCard("E-posta Değiştir", Icons.Default.Email) {
                Text("Güvenlik için yeni adresine bir doğrulama bağlantısı gönderilir.", style = MaterialTheme.typography.bodySmall)
                AppTextField(newEmail, { newEmail = it }, "Yeni e-posta", keyboardType = KeyboardType.Email)
                AppTextField(emailPassword, { emailPassword = it }, "Mevcut şifre", isPassword = true)
                LoadingButton("Doğrulama Bağlantısı Gönder", vm.busy == "email", onClick = { vm.changeEmail(newEmail, emailPassword) })
            }

            SectionCard("Şifre Değiştir", Icons.Default.Lock) {
                AppTextField(currentPassword, { currentPassword = it }, "Mevcut şifre", isPassword = true)
                AppTextField(newPassword, { newPassword = it }, "Yeni şifre", isPassword = true)
                AppTextField(confirmPassword, { confirmPassword = it }, "Yeni şifre (tekrar)", isPassword = true)
                LoadingButton("Şifreyi Değiştir", vm.busy == "password", onClick = { vm.changePassword(currentPassword, newPassword, confirmPassword) })
            }

            SectionCard("Şifre Sıfırlama", Icons.Default.LockReset) {
                Text("Mevcut şifreni hatırlamıyorsan ${u.email} adresine sıfırlama bağlantısı gönderebiliriz.", style = MaterialTheme.typography.bodySmall)
                LoadingButton(
                    "Sıfırlama Bağlantısı Gönder", vm.busy == "reset", onClick = { vm.sendReset(u.email) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                )
            }

            if (u.isAdmin) {
                SectionCard("Yönetici Araçları", Icons.Default.AdminPanelSettings) {
                    Text("Demo verisi 12 saha, 10 kullanıcı ve örnek rezervasyonlar ekler (tekrar çalıştırmak kayıt çoğaltmaz).", style = MaterialTheme.typography.bodySmall)
                    LoadingButton("Demo Verilerini Yükle", vm.busy == "seed", onClick = { vm.seed(context) }, icon = Icons.Default.CloudUpload)
                    Text("Tüm Firestore koleksiyonlarını JSON dosyası olarak cihaza kaydeder.", style = MaterialTheme.typography.bodySmall)
                    LoadingButton(
                        "Veritabanı Yedeği Al (JSON)", vm.busy == "backup",
                        onClick = { backupLauncher.launch("sahabul_yedek_${DateUtils.today()}.json") },
                        icon = Icons.Default.Backup,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    )
                }
            } else {
                SectionCard("Hesabı Pasifleştir", Icons.Default.PauseCircle) {
                    Text(
                        "Hesabın geçici olarak devre dışı kalır. Tekrar giriş yaptığında yeniden aktifleştirebilirsin.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = { showDeactivate = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Hesabımı Pasifleştir", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Çıkış Yap")
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDeactivate) ConfirmDialog(
        title = "Hesabı pasifleştir",
        text = "Hesabını pasifleştirmek istediğine emin misin? Oturumun kapatılacak.",
        confirmText = "Pasifleştir",
        danger = true,
        onConfirm = { vm.deactivate(onLogout) },
        onDismiss = { showDeactivate = false }
    )
}
