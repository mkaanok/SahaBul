package com.halisaha.app.ui.admin

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.Pitch
import com.halisaha.app.data.repository.PitchRepository
import com.halisaha.app.ui.components.*
import com.halisaha.app.util.AppException
import com.halisaha.app.util.DateUtils
import com.halisaha.app.util.ImageUtils
import com.halisaha.app.util.LocationHelper
import com.halisaha.app.util.formatTL
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// =====================================================================
//  ADMIN SAHA LİSTESİ
// =====================================================================
class AdminPitchesViewModel : ViewModel() {
    var message by mutableStateOf<String?>(null)
    val pitches: StateFlow<List<Pitch>?> = PitchRepository.observeAll()
        .catch { message = it.toUserMessage(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Satışa sunma / kaldırma (stok kontrolü PitchRepository içinde) */
    fun toggleActive(p: Pitch) = viewModelScope.launch {
        message = try {
            PitchRepository.setActive(p, !p.active)
            if (p.active) "${p.name} satıştan kaldırıldı." else "${p.name} satışa sunuldu."
        } catch (e: Exception) {
            e.toUserMessage()
        }
    }

    fun delete(p: Pitch) = viewModelScope.launch {
        message = try {
            PitchRepository.delete(p.id); "${p.name} silindi."
        } catch (e: Exception) {
            e.toUserMessage()
        }
    }
}

// =====================================================================
//  EKRAN 11 (Admin): ÜRÜN (SAHA) YÖNETİMİ
// =====================================================================
@Composable
fun AdminPitchesScreen(onAdd: () -> Unit, onEdit: (String) -> Unit, vm: AdminPitchesViewModel = viewModel()) {
    val pitches by vm.pitches.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var toDelete by remember { mutableStateOf<Pitch?>(null) }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    AppScaffold(
        title = "Saha Yönetimi",
        snackbar = snackbar,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Default.Add, contentDescription = null) }, text = { Text("Saha Ekle") })
        }
    ) { padding ->
        val list = pitches
        when {
            list == null -> CenterLoading()
            list.isEmpty() -> EmptyState(Icons.Default.SportsSoccer, "Henüz saha yok", "Sağ alttaki butonla ekleyebilir veya Profil > Demo Verilerini Yükle'yi kullanabilirsin.", Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { Text("${list.size} saha • ${list.count { it.active }} satışta", style = MaterialTheme.typography.labelLarge) }
                items(list, key = { it.id }) { p ->
                    AdminPitchRow(p, onToggle = { vm.toggleActive(p) }, onEdit = { onEdit(p.id) }, onDelete = { toDelete = p })
                }
            }
        }
    }
    toDelete?.let { p ->
        ConfirmDialog(
            title = "Sahayı sil",
            text = "\"${p.name}\" kalıcı olarak silinecek. Bu işlem geri alınamaz.",
            confirmText = "Sil",
            danger = true,
            onConfirm = { vm.delete(p) },
            onDismiss = { toDelete = null }
        )
    }
}

@Composable
private fun AdminPitchRow(p: Pitch, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val thumb = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
            if (p.photos.isNotEmpty()) Base64Image(p.photos.first(), thumb) else PitchPlaceholder(thumb)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("${formatTL(p.pricePerHour)}/saat • ${p.capacity} kişi", style = MaterialTheme.typography.bodySmall)
                Text("${DateUtils.hourRange(p.openHour, p.closeHour)} • Günlük stok: ${p.slotCount} saat", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (p.active) "Satışta" else "Satışta değil", style = MaterialTheme.typography.labelMedium, color = if (p.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = p.active, onCheckedChange = { onToggle() }, modifier = Modifier.height(24.dp))
                }
            }
            Column {
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Düzenle") }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Sil", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

// =====================================================================
//  SAHA EKLE / DÜZENLE VIEWMODEL
// =====================================================================
class PitchEditViewModel(handle: SavedStateHandle) : ViewModel() {
    private val pitchId: String = handle["pitchId"] ?: "new"
    val isNew = pitchId == "new"

    var name by mutableStateOf("")
    var description by mutableStateOf("")
    var capacity by mutableStateOf("14")
    var price by mutableStateOf("")
    var address by mutableStateOf("")
    var latitude by mutableStateOf("40.7656")
    var longitude by mutableStateOf("29.9408")
    var openHour by mutableStateOf("10")
    var closeHour by mutableStateOf("24")
    var active by mutableStateOf(true)
    val photos = mutableStateListOf<String>()

    var loading by mutableStateOf(!isNew); private set
    var saving by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    private var createdAt = 0L

    init {
        if (!isNew) viewModelScope.launch {
            try {
                val p = PitchRepository.get(pitchId) ?: throw AppException("Saha bulunamadı.")
                name = p.name; description = p.description; capacity = p.capacity.toString()
                price = p.pricePerHour.toLong().toString(); address = p.address
                latitude = p.latitude.toString(); longitude = p.longitude.toString()
                openHour = p.openHour.toString(); closeHour = p.closeHour.toString()
                active = p.active; createdAt = p.createdAt
                photos.clear(); photos.addAll(p.photos)
            } catch (e: Exception) {
                message = e.toUserMessage()
            } finally {
                loading = false
            }
        }
    }

    /** Fotoğraf EKLEME (index = null) veya GÜNCELLEME (index = değiştirilecek fotoğraf) */
    fun putPhoto(context: Context, uri: Uri, index: Int?) = viewModelScope.launch {
        val encoded = withContext(Dispatchers.IO) { runCatching { ImageUtils.uriToBase64(context, uri) }.getOrNull() }
        when {
            encoded == null -> message = "Fotoğraf okunamadı."
            index != null && index in photos.indices -> photos[index] = encoded
            photos.size >= MAX_PHOTOS -> message = "En fazla $MAX_PHOTOS fotoğraf eklenebilir."
            else -> photos.add(encoded)
        }
    }

    /** Fotoğraf SİLME */
    fun removePhoto(index: Int) {
        if (index in photos.indices) photos.removeAt(index)
    }

    fun useMyLocation(context: Context) = viewModelScope.launch {
        val loc = LocationHelper.current(context)
        if (loc == null) message = "Konum alınamadı."
        else {
            latitude = "%.6f".format(Locale.US, loc.latitude)
            longitude = "%.6f".format(Locale.US, loc.longitude)
            message = "Konum, cihazın GPS'inden alındı."
        }
    }

    fun save(onSaved: () -> Unit) {
        val pitch = try {
            Pitch(
                id = if (isNew) "" else pitchId,
                name = name.trim(),
                description = description.trim(),
                capacity = capacity.toIntOrNull() ?: throw AppException("Kapasite sayı olmalı."),
                pricePerHour = price.replace(',', '.').toDoubleOrNull() ?: throw AppException("Fiyat sayı olmalı."),
                address = address.trim(),
                latitude = latitude.replace(',', '.').toDoubleOrNull() ?: throw AppException("Enlem geçersiz."),
                longitude = longitude.replace(',', '.').toDoubleOrNull() ?: throw AppException("Boylam geçersiz."),
                openHour = openHour.toIntOrNull() ?: throw AppException("Açılış saati geçersiz."),
                closeHour = closeHour.toIntOrNull() ?: throw AppException("Kapanış saati geçersiz."),
                active = active,
                photos = photos.toList(),
                createdAt = createdAt
            )
        } catch (e: AppException) {
            message = e.message; return
        }
        viewModelScope.launch {
            saving = true
            try {
                PitchRepository.save(pitch)
                onSaved()
            } catch (e: Exception) {
                message = e.toUserMessage()
            } finally {
                saving = false
            }
        }
    }

    companion object { const val MAX_PHOTOS = 5 }
}

// =====================================================================
//  EKRAN 12 (Admin): SAHA EKLE / DÜZENLE (ad, açıklama, adet, fiyat, fotoğraf)
// =====================================================================
@Composable
fun PitchEditScreen(onBack: () -> Unit, vm: PitchEditViewModel = viewModel()) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    // Hangi fotoğrafın değiştirileceğini tutar (null = yeni fotoğraf ekle)
    var replaceIndex by remember { mutableStateOf<Int?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.putPhoto(context, uri, replaceIndex)
    }
    fun pickPhoto(index: Int?) {
        replaceIndex = index
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) vm.useMyLocation(context) else vm.message = "Konum izni verilmedi."
    }

    AppScaffold(title = if (vm.isNew) "Yeni Saha" else "Sahayı Düzenle", onBack = onBack, snackbar = snackbar) { padding ->
        if (vm.loading) { CenterLoading(); return@AppScaffold }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ----- Fotoğraflar -----
            SectionCard("Fotoğraflar (${vm.photos.size}/${PitchEditViewModel.MAX_PHOTOS})", Icons.Default.PhotoLibrary) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(vm.photos) { index, photo ->
                        Box(Modifier.size(110.dp).clip(RoundedCornerShape(12.dp))) {
                            Base64Image(photo, Modifier.fillMaxSize())
                            Row(Modifier.align(Alignment.BottomEnd).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                SmallIconButton(Icons.Default.Edit, "Fotoğrafı değiştir") { pickPhoto(index) }
                                SmallIconButton(Icons.Default.Delete, "Fotoğrafı sil") { vm.removePhoto(index) }
                            }
                        }
                    }
                    if (vm.photos.size < PitchEditViewModel.MAX_PHOTOS) item {
                        OutlinedCard(
                            onClick = { pickPhoto(null) },
                            modifier = Modifier.size(110.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Ekle", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // ----- Temel bilgiler -----
            SectionCard("Saha Bilgileri", Icons.Default.SportsSoccer) {
                AppTextField(vm.name, { vm.name = it }, "Saha adı")
                AppTextField(vm.description, { vm.description = it }, "Açıklama", minLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppTextField(vm.capacity, { vm.capacity = it }, "Kapasite (kişi)", Modifier.weight(1f), keyboardType = KeyboardType.Number)
                    AppTextField(vm.price, { vm.price = it }, "Saatlik fiyat (₺)", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppTextField(vm.openHour, { vm.openHour = it }, "Açılış (0-23)", Modifier.weight(1f), keyboardType = KeyboardType.Number)
                    AppTextField(vm.closeHour, { vm.closeHour = it }, "Kapanış (1-24)", Modifier.weight(1f), keyboardType = KeyboardType.Number)
                }
                val open = vm.openHour.toIntOrNull(); val close = vm.closeHour.toIntOrNull()
                if (open != null && close != null) Text(
                    "Günlük ${(close - open).coerceAtLeast(0)} saat dilimi satışa açılacak (stok).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ----- Konum -----
            SectionCard("Konum", Icons.Default.LocationOn) {
                AppTextField(vm.address, { vm.address = it }, "Adres")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppTextField(vm.latitude, { vm.latitude = it }, "Enlem", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    AppTextField(vm.longitude, { vm.longitude = it }, "Boylam", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                }
                OutlinedButton(onClick = {
                    if (LocationHelper.hasPermission(context)) vm.useMyLocation(context)
                    else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) {
                    Icon(Icons.Default.MyLocation, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Şu anki konumumu kullan (GPS)")
                }
            }

            // ----- Satış durumu -----
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Satışa sun", fontWeight = FontWeight.SemiBold)
                        Text("Kapalıysa kullanıcılar bu sahayı göremez.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = vm.active, onCheckedChange = { vm.active = it })
                }
            }

            LoadingButton(if (vm.isNew) "Sahayı Ekle" else "Değişiklikleri Kaydet", vm.saving, onClick = { vm.save(onBack) }, icon = Icons.Default.Save)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SmallIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = Color.Black.copy(alpha = 0.6f), contentColor = Color.White) {
        Icon(icon, contentDescription = description, Modifier.padding(6.dp).size(16.dp))
    }
}
