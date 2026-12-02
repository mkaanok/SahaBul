package com.halisaha.app.ui.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.Order
import com.halisaha.app.data.model.OrderStatus
import com.halisaha.app.data.repository.ReservationRepository
import com.halisaha.app.ui.components.*
import com.halisaha.app.ui.theme.Grass
import com.halisaha.app.ui.theme.Orange
import com.halisaha.app.ui.theme.Turf
import com.halisaha.app.util.formatTL
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminOrdersViewModel : ViewModel() {
    var message by mutableStateOf<String?>(null)
    var filter by mutableStateOf<String?>(OrderStatus.PENDING) // null = tümü

    /** Tüm siparişler (canlı, en yeni üstte) */
    val orders: StateFlow<List<Order>?> = ReservationRepository.observeAllOrders()
        .catch { message = it.toUserMessage(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun act(block: suspend () -> String) = viewModelScope.launch {
        message = try { block() } catch (e: Exception) { e.toUserMessage() }
    }

    fun approve(order: Order) = act { ReservationRepository.approve(order.id); "Rezervasyon onaylandı ✓" }
    fun reject(order: Order) = act { ReservationRepository.reject(order); "Rezervasyon reddedildi, saatler tekrar boşa çıktı." }
}

// =====================================================================
//  EKRAN 10 (Admin): SİPARİŞ TAKİBİ — tüm rezervasyonlar + onay/ret
// =====================================================================
@Composable
fun AdminOrdersScreen(vm: AdminOrdersViewModel = viewModel()) {
    val orders by vm.orders.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var toReject by remember { mutableStateOf<Order?>(null) }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    AppScaffold(title = "Rezervasyon Yönetimi", snackbar = snackbar) { padding ->
        val all = orders
        if (all == null) { CenterLoading(); return@AppScaffold }
        val visible = all.filter { vm.filter == null || it.status == vm.filter }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ----- Özet kartları -----
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Bekleyen", all.count { it.status == OrderStatus.PENDING }.toString(), Orange, Modifier.weight(1f))
                    StatCard("Onaylı", all.count { it.status == OrderStatus.APPROVED }.toString(), Grass, Modifier.weight(1f))
                    StatCard("Ciro", formatTL(all.filter { it.status == OrderStatus.APPROVED }.sumOf { it.total }), Turf, Modifier.weight(1.3f))
                }
            }
            // ----- Durum filtresi -----
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        OrderStatus.PENDING to "Bekleyen",
                        OrderStatus.APPROVED to "Onaylı",
                        OrderStatus.REJECTED to "Reddedilen",
                        OrderStatus.CANCELLED to "İptal",
                        null to "Tümü"
                    ).forEach { (status, label) ->
                        FilterChip(selected = vm.filter == status, onClick = { vm.filter = status }, label = { Text(label) })
                    }
                }
            }
            if (visible.isEmpty()) item { EmptyState(Icons.AutoMirrored.Filled.ReceiptLong, "Bu filtrede rezervasyon yok") }
            items(visible, key = { it.id }) { order ->
                OrderCard(order, showUser = true) {
                    if (order.status == OrderStatus.PENDING) {
                        OutlinedButton(onClick = { toReject = order }) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text("Reddet", color = MaterialTheme.colorScheme.error)
                        }
                        Button(onClick = { vm.approve(order) }) {
                            Icon(Icons.Default.Check, contentDescription = null); Text("Onayla")
                        }
                    }
                }
            }
        }
    }
    toReject?.let { order ->
        ConfirmDialog(
            title = "Rezervasyonu reddet",
            text = "${order.userName} kullanıcısının talebi reddedilecek ve saatler tekrar satışa açılacak.",
            confirmText = "Reddet",
            danger = true,
            onConfirm = { vm.reject(order) },
            onDismiss = { toReject = null }
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, color: Color, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = color)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        }
    }
}
