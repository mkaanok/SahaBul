package com.halisaha.app.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.halisaha.app.data.model.AppUser
import com.halisaha.app.ui.SessionViewModel
import com.halisaha.app.ui.admin.AdminOrdersScreen
import com.halisaha.app.ui.admin.AdminPitchesScreen
import com.halisaha.app.ui.admin.AdminUsersScreen
import com.halisaha.app.ui.admin.PitchEditScreen
import com.halisaha.app.ui.auth.ForgotPasswordScreen
import com.halisaha.app.ui.auth.LoginScreen
import com.halisaha.app.ui.auth.RegisterScreen
import com.halisaha.app.ui.auth.SplashScreen
import com.halisaha.app.ui.profile.ProfileScreen
import com.halisaha.app.ui.user.CartScreen
import com.halisaha.app.ui.user.HomeScreen
import com.halisaha.app.ui.user.MyOrdersScreen
import com.halisaha.app.ui.user.PitchDetailScreen

/** Uygulamadaki tüm ekranların (route) adları */
object Routes {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val FORGOT = "forgot"

    // User ekranları
    const val HOME = "home"
    const val CART = "cart"
    const val MY_ORDERS = "my_orders"
    const val PITCH_DETAIL = "pitch/{pitchId}"
    fun pitchDetail(id: String) = "pitch/$id"

    // Ortak
    const val PROFILE = "profile"

    // Admin ekranları
    const val ADMIN_ORDERS = "admin_orders"
    const val ADMIN_PITCHES = "admin_pitches"
    const val ADMIN_USERS = "admin_users"
    const val PITCH_EDIT = "pitch_edit/{pitchId}"
    fun pitchEdit(id: String) = "pitch_edit/$id"

    val AUTH = setOf(SPLASH, LOGIN, REGISTER, FORGOT)
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val userTabs = listOf(
    Tab(Routes.HOME, "Sahalar", Icons.Default.SportsSoccer),
    Tab(Routes.CART, "Sepet", Icons.Default.ShoppingCart),
    Tab(Routes.MY_ORDERS, "Rezervasyonlar", Icons.AutoMirrored.Filled.EventNote),
    Tab(Routes.PROFILE, "Profil", Icons.Default.Person)
)

private val adminTabs = listOf(
    Tab(Routes.ADMIN_ORDERS, "Rezervasyonlar", Icons.AutoMirrored.Filled.ReceiptLong),
    Tab(Routes.ADMIN_PITCHES, "Sahalar", Icons.Default.SportsSoccer),
    Tab(Routes.ADMIN_USERS, "Kullanıcılar", Icons.Default.Group),
    Tab(Routes.PROFILE, "Profil", Icons.Default.Person)
)

/** ROL TABANLI ERİŞİM: giriş yapan kişinin rolüne göre başlangıç ekranı seçilir. */
private fun homeRouteOf(user: AppUser) = if (user.isAdmin) Routes.ADMIN_ORDERS else Routes.HOME

private fun NavHostController.goHome(user: AppUser) = navigate(homeRouteOf(user)) {
    popUpTo(graph.id) { inclusive = true }
}

@Composable
fun AppNavHost(session: SessionViewModel) {
    val nav = rememberNavController()
    val user by session.user.collectAsStateWithLifecycle()
    val forcedMessage by session.forcedLogoutMessage.collectAsStateWithLifecycle()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    val tabs = if (user?.isAdmin == true) adminTabs else userTabs
    val showBottomBar = user != null && tabs.any { it.route == route }

    // Oturum kapanırsa (çıkış, pasifleştirme, admin dondurması) giriş ekranına dön
    LaunchedEffect(user, route) {
        if (user == null && route != null && route !in Routes.AUTH) {
            nav.navigate(Routes.LOGIN) { popUpTo(nav.graph.id) { inclusive = true } }
        }
    }

    forcedMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = session::consumeForcedLogout,
            title = { Text("Oturum kapatıldı") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = session::consumeForcedLogout) { Text("Tamam") } }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(tabs.first().route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, maxLines = 1) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = Routes.SPLASH, modifier = Modifier.padding(padding)) {
            // ---------- Kimlik doğrulama ----------
            composable(Routes.SPLASH) {
                SplashScreen(session) { restored ->
                    if (restored != null) nav.goHome(restored)
                    else nav.navigate(Routes.LOGIN) { popUpTo(Routes.SPLASH) { inclusive = true } }
                }
            }
            composable(Routes.LOGIN) {
                LoginScreen(
                    onLoggedIn = { u -> session.onLoggedIn(u); nav.goHome(u) },
                    onRegister = { nav.navigate(Routes.REGISTER) },
                    onForgot = { nav.navigate(Routes.FORGOT) }
                )
            }
            composable(Routes.REGISTER) {
                RegisterScreen(
                    onRegistered = { u -> session.onLoggedIn(u); nav.goHome(u) },
                    onBack = { nav.popBackStack() }
                )
            }
            composable(Routes.FORGOT) { ForgotPasswordScreen(onBack = { nav.popBackStack() }) }

            // ---------- User ----------
            composable(Routes.HOME) {
                HomeScreen(user = user, onPitchClick = { nav.navigate(Routes.pitchDetail(it)) })
            }
            composable(Routes.PITCH_DETAIL) {
                PitchDetailScreen(
                    onBack = { nav.popBackStack() },
                    onGoCart = { nav.navigate(Routes.CART) { popUpTo(Routes.HOME); launchSingleTop = true } }
                )
            }
            composable(Routes.CART) {
                CartScreen(
                    user = user,
                    onOrdered = { nav.navigate(Routes.MY_ORDERS) { popUpTo(Routes.HOME); launchSingleTop = true } },
                    onBrowse = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } }
                )
            }
            composable(Routes.MY_ORDERS) { MyOrdersScreen() }

            // ---------- Ortak ----------
            composable(Routes.PROFILE) { ProfileScreen(user = user, onLogout = session::logout) }

            // ---------- Admin ----------
            composable(Routes.ADMIN_ORDERS) { AdminOrdersScreen() }
            composable(Routes.ADMIN_PITCHES) {
                AdminPitchesScreen(
                    onAdd = { nav.navigate(Routes.pitchEdit("new")) },
                    onEdit = { nav.navigate(Routes.pitchEdit(it)) }
                )
            }
            composable(Routes.PITCH_EDIT) { PitchEditScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.ADMIN_USERS) { AdminUsersScreen(currentUid = user?.uid) }
        }
    }
}
