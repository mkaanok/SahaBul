package com.halisaha.app.ui.user

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.CartItem
import com.halisaha.app.data.model.Pitch
import com.halisaha.app.data.model.slotKey
import com.halisaha.app.data.repository.AuthRepository
import com.halisaha.app.data.repository.CartRepository
import com.halisaha.app.data.repository.ExternalRepository
import com.halisaha.app.data.repository.HourWeather
import com.halisaha.app.data.repository.PitchRepository
import com.halisaha.app.data.repository.ReservationRepository
import com.halisaha.app.ui.components.*
import com.halisaha.app.ui.theme.Amber
import com.halisaha.app.ui.theme.Grass
import com.halisaha.app.ui.theme.TakenGray
import com.halisaha.app.util.DateUtils
import com.halisaha.app.util.WeatherText
import com.halisaha.app.util.formatTL
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Bir saat diliminin arayüzdeki durumu */
enum class SlotState { AVAILABLE, IN_CART, TAKEN, PAST }

@OptIn(ExperimentalCoroutinesApi::class)
class PitchDetailViewModel(handle: SavedStateHandle) : ViewModel() {
    val pitchId: String = checkNotNull(handle["pitchId"])
    val days: List<LocalDate> = DateUtils.nextDays(14) // 14 günlük rezervasyon penceresi

    private val _selectedDate = MutableStateFlow(days.first())
    val selectedDate: StateFlow<LocalDate> = _selectedDate

    var message by mutableStateOf<String?>(null)
    var weather by mutableStateOf<Map<Int, HourWeather>>(emptyMap()); private set
    var holidays by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var notFound by mutableStateOf(false); private set
    private var weatherJob: Job? = null

    val pitch: StateFlow<Pitch?> = PitchRepository.observe(pitchId)
        .onEach { if (it == null) notFound = true }
        .catch { message = it.toUserMessage(); emit(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Seçili gündeki dolu saatler. Tarih değişince eski dinleyici kapanır, yenisi açılır. */
    val takenHours: StateFlow<Set<Int>> = _selectedDate
        .flatMapLatest { ReservationRepository.observeTakenHours(pitchId, it.toString()) }
        .catch { emit(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val cart: StateFlow<List<CartItem>> = (AuthRepository.uid?.let { CartRepository.observe(it) } ?: flowOf(emptyList()))
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // API 3: Nager.Date resmi tatilleri
        viewModelScope.launch {
            holidays = runCatching { ExternalRepository.holidaysBetween(days.first(), days.last()) }.getOrDefault(emptyMap())
        }
        // Saha bilgisi gelince (koordinatlar lazım) hava tahminini yükle
        viewModelScope.launch {
            pitch.filterNotNull().first()
            loadWeather()
        }
    }

    fun selectDate(date: LocalDate) {
        _selectedDate.value = date
        loadWeather()
    }

    /** API 1: seçili gün için saatlik hava tahmini */
    private fun loadWeather() {
        val p = pitch.value ?: return
        val date = _selectedDate.value.toString()
        weatherJob?.cancel()
        weatherJob = viewModelScope.launch {
            weather = emptyMap()
            weather = runCatching { ExternalRepository.hourlyWeather(p.latitude, p.longitude, date) }.getOrDefault(emptyMap())
        }
    }

    /**
     * Saat diliminin durumunu belirler. Öncelik sırası önemli:
     * DOLU > GEÇMİŞ > SEPETTE > BOŞ
     */
    fun slotState(hour: Int, taken: Set<Int>, cart: List<CartItem>): SlotState {
        val date = _selectedDate.value.toString()
        return when {
            hour in taken -> SlotState.TAKEN
            DateUtils.isPast(date, hour) -> SlotState.PAST
            cart.any { it.key == slotKey(pitchId, date, hour) } -> SlotState.IN_CART
            else -> SlotState.AVAILABLE
        }
    }

    /** Boş saate dokununca sepete ekler, sepetteki saate dokununca çıkarır. */
    fun toggleSlot(hour: Int) {
        val p = pitch.value ?: return
        val uid = AuthRepository.uid ?: return
        val date = _selectedDate.value.toString()
        when (slotState(hour, takenHours.value, cart.value)) {
            SlotState.TAKEN, SlotState.PAST -> return // DOLU veya geçmiş saat seçilemez
            SlotState.IN_CART -> viewModelScope.launch {
                runCatching { CartRepository.remove(uid, slotKey(p.id, date, hour)) }
                    .onFailure { message = it.toUserMessage() }
            }
            SlotState.AVAILABLE -> viewModelScope.launch {
                val item = CartItem(p.id, p.name, date, hour, p.pricePerHour, System.currentTimeMillis())
                runCatching { CartRepository.add(uid, item) }
                    .onSuccess { message = "${DateUtils.slotLabel(hour)} sepete eklendi" }
                    .onFailure { message = it.toUserMessage() }
            }
        }
    }
}

// =====================================================================
//  EKRAN 6: SAHA DETAYI + TARİH ve SAAT SEÇİMİ
// =====================================================================
@Composable
fun PitchDetailScreen(onBack: () -> Unit, onGoCart: () -> Unit, vm: PitchDetailViewModel = viewModel()) {
    val pitch by vm.pitch.collectAsStateWithLifecycle()
    val taken by vm.takenHours.collectAsStateWithLifecycle()
    val cart by vm.cart.collectAsStateWithLifecycle()
    val selectedDate by vm.selectedDate.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    MessageEffect(vm.message, snackbar) { vm.message = null }

    AppScaffold(
        title = pitch?.name ?: "Saha",
        onBack = onBack,
        snackbar = snackbar,
        bottomBar = { if (cart.isNotEmpty()) CartBar(cart, onGoCart) }
    ) { padding ->
        val p = pitch
        if (p == null) {
            if (vm.notFound) EmptyState(Icons.Default.SportsSoccer, "Saha bulunamadı", "Bu saha kaldırılmış olabilir.")
            else CenterLoading()
            return@AppScaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PhotoPager(p)

            // ----- Saha bilgileri -----
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(p.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(p.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                InfoRow(Icons.Default.LocationOn, p.address)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    InfoRow(Icons.Default.Groups, "${p.capacity} kişi")
                    InfoRow(Icons.Default.Payments, "${formatTL(p.pricePerHour)} / saat")
                }
                OutlinedButton(onClick = {
                    // Harita uygulamasında yol tarifi (Google Maps URL şeması, API anahtarı gerekmez)
                    val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${p.latitude},${p.longitude}")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                }) {
                    Icon(Icons.Default.Directions, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Yol Tarifi Al")
                }
            }

            // ----- Tarih seçici -----
            Text("Tarih Seç", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.days) { day ->
                    DateChip(day, selected = day == selectedDate, holiday = vm.holidays[day.toString()] != null) { vm.selectDate(day) }
                }
            }
            vm.holidays[selectedDate.toString()]?.let { name ->
                Text("🎉 Resmi tatil: $name", color = Amber, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
            }

            // ----- Saat seçici -----
            val freeCount = p.hours.count { vm.slotState(it, taken, cart) == SlotState.AVAILABLE }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Saat Seç", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    if (freeCount == 0) "Bu gün boş saat yok" else "$freeCount boş saat",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (freeCount == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                p.hours.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { hour ->
                            SlotChip(
                                hour = hour,
                                state = vm.slotState(hour, taken, cart),
                                price = p.pricePerHour,
                                weather = vm.weather[hour],
                                modifier = Modifier.weight(1f),
                                onClick = { vm.toggleSlot(hour) }
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Legend()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PhotoPager(p: Pitch) {
    if (p.photos.isEmpty()) {
        PitchPlaceholder(Modifier.fillMaxWidth().height(180.dp)); return
    }
    val pagerState = rememberPagerState { p.photos.size }
    Box {
        HorizontalPager(pagerState, Modifier.fillMaxWidth().height(230.dp)) { page ->
            Base64Image(p.photos[page], Modifier.fillMaxSize())
        }
        if (p.photos.size > 1) Row(
            Modifier.align(Alignment.BottomCenter).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(p.photos.size) { i ->
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (i == pagerState.currentPage) Color.White else Color.White.copy(alpha = 0.5f))
                )
            }
        }
    }
}

@Composable
private fun DateChip(day: LocalDate, selected: Boolean, holiday: Boolean, onClick: () -> Unit) {
    val today = DateUtils.today()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, if (holiday) Amber else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when (day) { today -> "Bugün"; today.plusDays(1) -> "Yarın"; else -> DateUtils.dayName(day) },
                style = MaterialTheme.typography.labelMedium
            )
            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(DateUtils.monthShort(day) + if (holiday) " 🎉" else "", style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * Saat kutucuğu. DOLU ve GEÇMİŞ saatlerde enabled = false olduğu için
 * kullanıcı bu kutucuklara TIKLAYAMAZ (isterdeki temel kural).
 */
@Composable
private fun SlotChip(hour: Int, state: SlotState, price: Double, weather: HourWeather?, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background = when (state) {
        SlotState.AVAILABLE -> colors.surface
        SlotState.IN_CART -> colors.primary
        SlotState.TAKEN -> TakenGray.copy(alpha = 0.25f)
        SlotState.PAST -> colors.surfaceVariant.copy(alpha = 0.5f)
    }
    val content = when (state) {
        SlotState.IN_CART -> colors.onPrimary
        SlotState.AVAILABLE -> colors.onSurface
        else -> colors.onSurface.copy(alpha = 0.4f)
    }
    Surface(
        onClick = onClick,
        enabled = state == SlotState.AVAILABLE || state == SlotState.IN_CART,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = background,
        contentColor = content,
        border = if (state == SlotState.AVAILABLE) BorderStroke(1.5.dp, Grass) else null
    ) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(DateUtils.slotLabel(hour), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                when (state) {
                    SlotState.TAKEN -> "DOLU"
                    SlotState.PAST -> "Geçti"
                    SlotState.IN_CART -> "Sepette ✓"
                    SlotState.AVAILABLE -> formatTL(price)
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (state == SlotState.TAKEN) FontWeight.Bold else FontWeight.Normal
            )
            if (weather != null && state != SlotState.PAST) {
                Text(
                    "${WeatherText.emoji(weather.code)} ${weather.temperature?.let { "%.0f°".format(it) } ?: ""}" +
                        (weather.rainChance?.takeIf { it > 0 }?.let { " %$it" } ?: ""),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun Legend() {
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        LegendItem(MaterialTheme.colorScheme.surface, Grass, "Boş")
        LegendItem(MaterialTheme.colorScheme.primary, null, "Sepette")
        LegendItem(TakenGray.copy(alpha = 0.25f), null, "Dolu")
    }
}

@Composable
private fun LegendItem(fill: Color, border: Color?, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.size(14.dp), shape = RoundedCornerShape(4.dp), color = fill, border = border?.let { BorderStroke(1.5.dp, it) }) {}
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun CartBar(cart: List<CartItem>, onGoCart: () -> Unit) {
    Surface(tonalElevation = 6.dp, shadowElevation = 8.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("${cart.size} saat seçildi", fontWeight = FontWeight.Bold)
                Text("Toplam ${formatTL(cart.sumOf { it.price })}", color = MaterialTheme.colorScheme.primary)
            }
            Button(onClick = onGoCart, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.ShoppingCart, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Sepete Git")
            }
        }
    }
}
