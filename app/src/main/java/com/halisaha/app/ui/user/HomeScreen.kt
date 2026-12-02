package com.halisaha.app.ui.user

import android.Manifest
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.data.model.Pitch
import com.halisaha.app.data.repository.ExternalRepository
import com.halisaha.app.data.repository.PitchRepository
import com.halisaha.app.data.repository.WeatherNow
import com.halisaha.app.ui.components.*
import com.halisaha.app.ui.theme.GrassDark
import com.halisaha.app.ui.theme.Turf
import com.halisaha.app.util.DateUtils
import com.halisaha.app.util.LocationHelper
import com.halisaha.app.util.WeatherText
import com.halisaha.app.util.formatTL
import com.halisaha.app.util.toUserMessage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel : ViewModel() {
    var query by mutableStateOf("")
    var message by mutableStateOf<String?>(null)
    var location by mutableStateOf<Location?>(null); private set
    var weather by mutableStateOf<WeatherNow?>(null); private set

    /** Satıştaki sahalar (Firestore'dan canlı). null = yükleniyor */
    val pitches: StateFlow<List<Pitch>?> = PitchRepository.observeActive()
        .catch { message = it.toUserMessage(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        loadWeather(40.7656, 29.9408, "İzmit") // konum izni yoksa varsayılan: İzmit
    }

    fun onLocation(loc: Location?, silent: Boolean = false) {
        if (loc == null) {
            if (!silent) message = "Konum alınamadı. Cihazın konum servisi açık mı?"
            return
        }
        location = loc
        loadWeather(loc.latitude, loc.longitude, "Bulunduğun konum")
    }

    private fun loadWeather(lat: Double, lon: Double, place: String) {
        viewModelScope.launch {
            runCatching { ExternalRepository.currentWeather(lat, lon, place) }.getOrNull()?.let { weather = it }
        }
    }

    fun distanceTo(p: Pitch): Double? =
        location?.let { LocationHelper.distanceKm(it.latitude, it.longitude, p.latitude, p.longitude) }

    /** Arama filtresi + konum varsa en yakından uzağa sıralama */
    fun visible(list: List<Pitch>): List<Pitch> {
        val q = query.trim().lowercase()
        val filtered = list.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.address.lowercase().contains(q) }
        return if (location != null) filtered.sortedBy { distanceTo(it) } else filtered
    }
}

// =====================================================================
//  EKRAN 5: SAHALAR (ürün listesi) + anlık hava durumu + GPS ile en yakın
// =====================================================================
@Composable
fun HomeScreen(user: AppUser?, onPitchClick: (String) -> Unit, vm: HomeViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pitches by vm.pitches.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(vm.message, snackbar) { vm.message = null }

    // Çalışma zamanı konum izni isteği
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) scope.launch { vm.onLocation(LocationHelper.current(context)) }
        else vm.message = "Konum izni verilmedi; sahalar alfabetik listeleniyor."
    }
    val requestLocation = {
        if (LocationHelper.hasPermission(context)) scope.launch { vm.onLocation(LocationHelper.current(context)) }
        else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    // İzin daha önce verildiyse sessizce konumu al
    LaunchedEffect(Unit) {
        if (vm.location == null && LocationHelper.hasPermission(context)) vm.onLocation(LocationHelper.current(context), silent = true)
    }

    val firstName = user?.fullName?.substringBefore(' ').orEmpty()
    AppScaffold(
        title = "Merhaba $firstName 👋",
        snackbar = snackbar,
        actions = {
            IconButton(onClick = { requestLocation() }) { Icon(Icons.Default.MyLocation, contentDescription = "Yakınımdaki sahalar") }
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { WeatherCard(vm.weather) }
            item {
                OutlinedTextField(
                    value = vm.query,
                    onValueChange = { vm.query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Saha veya ilçe ara…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            }
            if (vm.location != null) item {
                Text("📍 Sana en yakın sahalar önce gösteriliyor", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            val list = pitches
            when {
                list == null -> item { CenterLoading(Modifier.fillMaxWidth().height(200.dp)) }
                vm.visible(list).isEmpty() -> item {
                    EmptyState(Icons.Default.SportsSoccer, "Saha bulunamadı", "Arama kelimesini değiştir ya da daha sonra tekrar dene.")
                }
                else -> items(vm.visible(list), key = { it.id }) { pitch ->
                    PitchCard(pitch, vm.distanceTo(pitch)) { onPitchClick(pitch.id) }
                }
            }
        }
    }
}

/** API 1 (Open-Meteo): anlık hava durumu kartı */
@Composable
private fun WeatherCard(weather: WeatherNow?) {
    Box(
        Modifier.fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(GrassDark, Turf)), RoundedCornerShape(18.dp))
            .padding(18.dp)
    ) {
        if (weather == null) {
            Text("Hava durumu yükleniyor…", color = Color.White)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(WeatherText.emoji(weather.code), fontSize = 42.sp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("%.0f°C • %s".format(weather.temperature, WeatherText.description(weather.code)), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(
                        "${weather.place}" + (weather.windSpeed?.let { " • Rüzgâr %.0f km/s".format(it) } ?: ""),
                        color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        if (WeatherText.isWet(weather.code)) "Yağış var, kapalı sahaları tercih edebilirsin ☔" else "Maç için harika bir gün! ⚽",
                        color = Color.White, style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
fun PitchCard(pitch: Pitch, distanceKm: Double?, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Box {
            val imageModifier = Modifier.fillMaxWidth().height(150.dp)
            if (pitch.photos.isNotEmpty()) Base64Image(pitch.photos.first(), imageModifier) else PitchPlaceholder(imageModifier)
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                shape = RoundedCornerShape(bottomStart = 14.dp),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Text(
                    "${formatTL(pitch.pricePerHour)} / saat",
                    color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(pitch.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            InfoRow(Icons.Default.LocationOn, pitch.address)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                InfoRow(Icons.Default.Groups, "${pitch.capacity} kişi")
                InfoRow(Icons.Default.Schedule, DateUtils.hourRange(pitch.openHour, pitch.closeHour))
                distanceKm?.let { InfoRow(Icons.Default.NearMe, "%.1f km".format(it)) }
            }
        }
    }
}
