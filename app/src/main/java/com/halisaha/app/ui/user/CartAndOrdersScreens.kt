package com.halisaha.app.ui.user

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.model.CartItem
import com.halisaha.app.data.model.Order
import com.halisaha.app.data.model.OrderStatus
import com.halisaha.app.data.remote.RatesResponse
import com.halisaha.app.data.repository.AuthRepository
import com.halisaha.app.data.repository.CartRepository
import com.halisaha.app.data.repository.CheckoutResult
import com.halisaha.app.data.repository.ExternalRepository
import com.halisaha.app.data.repository.ReservationRepository
import com.halisaha.app.ui.components.*
import com.halisaha.app.util.DateUtils
import com.halisaha.app.util.formatTL
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// =====================================================================
//  SEPET VIEWMODEL
// =====================================================================
class CartViewModel : ViewModel() {
    private val uid = AuthRepository.uid
    var message by mutableStateOf<String?>(null)
    var conflictText by mutableStateOf<String?>(null)
    var orderPlaced by mutableStateOf(false)
    var loading by mutableStateOf(false); private set
    var rates by mutableStateOf<RatesResponse?>(null); private set

    val items: StateFlow<List<CartItem>?> = (uid?.let { CartRepository.observe(it) } ?: flowOf(emptyList()))
        .catch { message = it.toUserMessage(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // API 2: Frankfurter döviz kurları
        viewModelScope.launch { rates = runCatching { ExternalRepository.rates() }.getOrNull() }
    }

    fun remove(item: CartItem) {
        val id = uid ?: return
        viewModelScope.launch {
            runCatching { CartRepository.remove(id, item.key) }.onFailure { message = it.toUserMessage() }
        }
    }

    fun checkout(user: AppUser?) {
        if (user == null) return
        viewModelScope.launch {
            loading = true
            try {
                when (val result = ReservationRepository.checkout(user, items.value.orEmpty())) {
                    is CheckoutResult.Success -> orderPlaced = true
                    is CheckoutResult.Conflict -> conflictText =
                        "Şu saatler az önce başka biri tarafından rezerve edildi ve sepetinden çıkarıldı:\n\n" +
                            result.items.joinToString("\n") { "• ${it.pitchName} — ${DateUtils.pretty(it.date)} ${DateUtils.slotLabel(it.hour)}" }
                }
            } catch (e: Exception) {
                message = e.toUserMessage()
            } finally {
                loading = false
            }
        }
    }
}

// =====================================================================
//  EKRAN 7: SEPET (ekle/çıkar, toplam tutar, döviz karşılığı, sipariş ver)
// =====================================================================
@Composable
fun CartScreen(user: AppUser?, onOrdered: () -> Unit, onBrowse: () -> Unit, vm: CartViewModel = viewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    AppScaffold(title = "Sepetim", snackbar = snackbar) { padding ->
        val list = items
        when {
            list == null -> CenterLoading()
            list.isEmpty() -> Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(Icons.Default.ShoppingCart, "Sepetin boş", "Bir saha seçip boş saatlere dokunarak sepete ekleyebilirsin.")
                Button(onClick = onBrowse) { Text("Sahalara Göz At") }
            }
            else -> Column(Modifier.fillMaxSize().padding(padding)) {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.key }) { item -> CartRow(item) { vm.remove(item) } }
                }
                CartSummary(list, vm.rates, vm.loading) { vm.checkout(user) }
            }
        }
    }

    if (vm.orderPlaced) AlertDialog(
        onDismissRequest = {},
        icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Talebin alındı!") },
        text = { Text("Saatlerin senin adına ayrıldı. İşletme onayladığında rezervasyonunun durumu \"Onaylandı\" olarak güncellenecek.") },
        confirmButton = { TextButton(onClick = { vm.orderPlaced = false; onOrdered() }) { Text("Rezervasyonlarıma Git") } }
    )
    vm.conflictText?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.conflictText = null },
            title = { Text("Bazı saatler doldu") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { vm.conflictText = null }) { Text("Tamam") } }
        )
    }
}

@Composable
private fun CartRow(item: CartItem, onRemove: () -> Unit) {
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("⚽ ${item.pitchName}", fontWeight = FontWeight.Bold)
                Text(DateUtils.pretty(item.date), style = MaterialTheme.typography.bodySmall)
                Text(DateUtils.slotLabel(item.hour), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
            Text(formatTL(item.price), fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = "Sepetten çıkar", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CartSummary(list: List<CartItem>, rates: RatesResponse?, loading: Boolean, onCheckout: () -> Unit) {
    val total = list.sumOf { it.price }
    Surface(tonalElevation = 4.dp, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Toplam (${list.size} saat)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(formatTL(total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            // API 2: Döviz karşılığı (yabancı öğrenciler / turistler için)
            val usd = rates?.rates?.get("USD")
            val eur = rates?.rates?.get("EUR")
            Text(
                if (usd != null && eur != null) "≈ $%.2f  •  €%.2f   (kur tarihi: %s)".format(total * usd, total * eur, rates?.date ?: "-")
                else "Döviz kuru bilgisi alınamadı.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("Ödeme sahada yapılır. Talebin işletme onayına gönderilir.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LoadingButton("Rezervasyon Talebi Gönder", loading, onClick = onCheckout, icon = Icons.Default.Check)
        }
    }
}

// =====================================================================
//  EKRAN 8: REZERVASYONLARIM (kullanıcının siparişleri)
// =====================================================================
class MyOrdersViewModel : ViewModel() {
    var message by mutableStateOf<String?>(null)
    val orders: StateFlow<List<Order>?> = (AuthRepository.uid?.let { ReservationRepository.observeUserOrders(it) } ?: flowOf(emptyList()))
        .catch { message = it.toUserMessage(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun cancel(order: Order) = viewModelScope.launch {
        runCatching { ReservationRepository.cancel(order) }
            .onSuccess { message = "Rezervasyon iptal edildi, saatler tekrar boşa çıktı." }
            .onFailure { message = it.toUserMessage() }
    }
}

@Composable
fun MyOrdersScreen(vm: MyOrdersViewModel = viewModel()) {
    val orders by vm.orders.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var toCancel by remember { mutableStateOf<Order?>(null) }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    AppScaffold(title = "Rezervasyonlarım", snackbar = snackbar) { padding ->
        val list = orders
        when {
            list == null -> CenterLoading()
            list.isEmpty() -> EmptyState(Icons.AutoMirrored.Filled.EventNote, "Henüz rezervasyonun yok", "İlk maçını ayarlamak için bir saha seç!", Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(list, key = { it.id }) { order ->
                    OrderCard(order, showUser = false) {
                        if (order.status == OrderStatus.PENDING) {
                            OutlinedButton(onClick = { toCancel = order }) { Text("İptal Et", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
    toCancel?.let { order ->
        ConfirmDialog(
            title = "Rezervasyonu iptal et",
            text = "Bu talebi iptal etmek istediğine emin misin? Saatler başkalarının kiralamasına açılacak.",
            confirmText = "İptal Et",
            danger = true,
            onConfirm = { vm.cancel(order) },
            onDismiss = { toCancel = null }
        )
    }
}
