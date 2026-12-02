package com.halisaha.app.ui.admin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.model.Roles
import com.halisaha.app.data.repository.UserRepository
import com.halisaha.app.ui.components.*
import com.halisaha.app.ui.theme.Danger
import com.halisaha.app.ui.theme.Orange
import com.halisaha.app.ui.theme.TakenGray
import com.halisaha.app.ui.theme.Turf
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminUsersViewModel : ViewModel() {
    var message by mutableStateOf<String?>(null)
    var query by mutableStateOf("")

    val users: StateFlow<List<AppUser>?> = UserRepository.observeAll()
        .catch { message = it.toUserMessage(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun act(block: suspend () -> String) = viewModelScope.launch {
        message = try { block() } catch (e: Exception) { e.toUserMessage() }
    }

    fun save(u: AppUser, fullName: String, phone: String, role: String) = act {
        UserRepository.update(u.uid, fullName.trim(), phone.trim(), role); "${fullName.trim()} güncellendi."
    }

    fun toggleFreeze(u: AppUser) = act {
        UserRepository.setFrozen(u.uid, !u.frozen)
        if (u.frozen) "${u.fullName} hesabı çözüldü." else "${u.fullName} hesabı donduruldu."
    }

    fun delete(u: AppUser) = act { UserRepository.delete(u.uid); "${u.fullName} silindi." }
}

// =====================================================================
//  EKRAN 13 (Admin): KULLANICI YÖNETİMİ (görüntüle, güncelle, dondur, sil)
// =====================================================================
@Composable
fun AdminUsersScreen(currentUid: String?, vm: AdminUsersViewModel = viewModel()) {
    val users by vm.users.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<AppUser?>(null) }
    var toDelete by remember { mutableStateOf<AppUser?>(null) }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    AppScaffold(title = "Kullanıcı Yönetimi", snackbar = snackbar) { padding ->
        val list = users
        if (list == null) { CenterLoading(); return@AppScaffold }
        val q = vm.query.trim().lowercase()
        val visible = list.filter { q.isEmpty() || it.fullName.lowercase().contains(q) || it.email.lowercase().contains(q) }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                OutlinedTextField(
                    value = vm.query, onValueChange = { vm.query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("İsim veya e-posta ara…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true, shape = RoundedCornerShape(14.dp)
                )
            }
            item { Text("${list.size} kullanıcı • ${list.count { it.frozen }} dondurulmuş", style = MaterialTheme.typography.labelLarge) }
            items(visible, key = { it.uid }) { u ->
                UserRow(
                    user = u,
                    isSelf = u.uid == currentUid,
                    onEdit = { editing = u },
                    onFreeze = { vm.toggleFreeze(u) },
                    onDelete = { toDelete = u }
                )
            }
        }
    }

    editing?.let { u -> EditUserDialog(u, onDismiss = { editing = null }) { name, phone, role -> vm.save(u, name, phone, role); editing = null } }
    toDelete?.let { u ->
        ConfirmDialog(
            title = "Kullanıcıyı sil",
            text = "${u.fullName} kullanıcısının profili ve sepeti silinecek; bir daha giriş yapamayacak.",
            confirmText = "Sil", danger = true,
            onConfirm = { vm.delete(u) }, onDismiss = { toDelete = null }
        )
    }
}

@Composable
private fun UserRow(user: AppUser, isSelf: Boolean, onEdit: () -> Unit, onFreeze: () -> Unit, onDelete: () -> Unit) {
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(user.fullName)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(user.fullName + if (isSelf) " (sen)" else "", fontWeight = FontWeight.Bold, maxLines = 1)
                Text(user.email, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (user.isAdmin) TagChip("Admin", Orange)
                    if (user.frozen) TagChip("Donduruldu", Danger)
                    if (!user.active) TagChip("Pasif", TakenGray)
                }
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Düzenle") }
            if (!isSelf) {
                IconButton(onClick = onFreeze) {
                    Icon(
                        if (user.frozen) Icons.Default.LockOpen else Icons.Default.AcUnit,
                        contentDescription = if (user.frozen) "Hesabı çöz" else "Hesabı dondur",
                        tint = if (user.frozen) Turf else MaterialTheme.colorScheme.secondary
                    )
                }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Sil", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun EditUserDialog(user: AppUser, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf(user.fullName) }
    var phone by remember { mutableStateOf(user.phone) }
    var role by remember { mutableStateOf(user.role) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kullanıcıyı Düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(user.email, style = MaterialTheme.typography.bodySmall)
                AppTextField(name, { name = it }, "Ad Soyad")
                AppTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
                Text("Rol", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = role == Roles.USER, onClick = { role = Roles.USER }, label = { Text("Kullanıcı") })
                    FilterChip(selected = role == Roles.ADMIN, onClick = { role = Roles.ADMIN }, label = { Text("Admin") })
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onSave(name, phone, role) }) { Text("Kaydet") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } }
    )
}
