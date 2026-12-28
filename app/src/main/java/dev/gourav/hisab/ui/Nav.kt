package dev.gourav.hisab.ui

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.gourav.hisab.data.AppState

/** Something handed over from outside: a shared file, a shared message, or a tapped notification. */
data class Incoming(val file: Uri? = null, val text: String? = null, val open: String? = null)

private class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(
    Tab("home", "Home", Icons.Outlined.Home), Tab("transactions", "Transactions", Icons.AutoMirrored.Outlined.List),
    Tab("insights", "Insights", Icons.Outlined.Insights), Tab("plan", "Plan", Icons.Outlined.DonutLarge),
)

/** Switches tabs. With [fresh], opens the tab itself rather than the page it was last left on. */
fun NavHostController.tab(route: String, fresh: Boolean = false) = navigate(route) {
    popUpTo("home") { saveState = !fresh }
    launchSingleTop = true
    restoreState = !fresh
}

@Composable
fun HisabNav(vm: HisabViewModel, state: AppState, incoming: Incoming?, onHandled: () -> Unit) {
    val nav = rememberNavController()
    // Decided once. Finishing the welcome page must not rebuild the graph and lose what was just opened.
    val start = rememberSaveable { if (state.settings.onboarded) "home" else "welcome" }
    val snack = remember { SnackbarHostState() }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val review = { to: String -> nav.navigate(to) { launchSingleTop = true } }

    LaunchedEffect(Unit) {
        vm.notices.collect { n ->
            snack.currentSnackbarData?.dismiss()
            if (snack.showSnackbar(n.text, n.action, duration = if (n.action != null) SnackbarDuration.Long else SnackbarDuration.Short) == SnackbarResult.ActionPerformed) n.onAction()
        }
    }
    LaunchedEffect(incoming) {
        val i = incoming ?: return@LaunchedEffect
        onHandled()
        when {
            i.file != null -> vm.openFile(i.file, go = review)
            i.text != null -> vm.readPasted(i.text, review)
            i.open == "add" -> nav.navigate("tx/0")
            i.open == "sync" -> nav.navigate("sync") { launchSingleTop = true }
            i.open != null && tabs.any { it.route == i.open } -> nav.tab(i.open, fresh = true)
        }
    }

    Scaffold(
        containerColor = LocalInk.current.paper,
        // During setup, sit above the two buttons instead of covering them.
        snackbarHost = { SnackbarHost(snack, if (route == "welcome") Modifier.navigationBarsPadding().padding(bottom = 124.dp) else Modifier) },
        floatingActionButton = {
            if (route == "home" || route == "transactions") FloatingActionButton({ nav.navigate("tx/0") }, containerColor = LocalInk.current.accent, contentColor = LocalInk.current.onAccent) { Icon(Icons.Outlined.Add, "Add a transaction") }
        },
        bottomBar = {
            if (tabs.any { it.route == route }) NavigationBar(containerColor = LocalInk.current.raised, tonalElevation = 0.dp) {
                tabs.forEach { t ->
                    NavigationBarItem(route == t.route, { nav.tab(t.route) }, icon = { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = LocalInk.current.wash, selectedIconColor = LocalInk.current.accent, selectedTextColor = LocalInk.current.ink))
                }
            }
        },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
    ) { pad ->
        NavHost(
            nav, start, Modifier.padding(pad).consumeWindowInsets(pad),
            enterTransition = { fadeIn(tween(160)) }, exitTransition = { fadeOut(tween(120)) }, popEnterTransition = { fadeIn(tween(160)) }, popExitTransition = { fadeOut(tween(120)) },
        ) {
            val id = listOf(navArgument("id") { type = NavType.LongType })
            composable("welcome") { Onboarding(vm, state, review) { nav.navigate("home") { popUpTo("welcome") { inclusive = true } } } }
            composable("home") { Home(vm, state, nav, review) }
            composable("transactions") { Transactions(state, nav, null, null) }
            composable("list?category={category}&account={account}", listOf(navArgument("category") { type = NavType.LongType; defaultValue = -1L }, navArgument("account") { type = NavType.LongType; defaultValue = -1L })) {
                Transactions(state, nav, it.arguments!!.getLong("category").takeIf { v -> v >= 0 }, it.arguments!!.getLong("account").takeIf { v -> v >= 0 })
            }
            composable("insights") { InsightsScreen(state, nav) }
            composable("plan") { Plan(vm, state, nav) }
            composable("sync") { Sync(vm, state, nav, review) }
            composable("pick") { PickAccounts(vm, state, back = { nav.popBackStack() }) { to -> nav.navigate(to) { popUpTo("pick") { inclusive = true } } } }
            composable("spend/{id}?span={span}&back={back}&account={account}", id + listOf(navArgument("span") { defaultValue = "MONTH" }, navArgument("back") { type = NavType.IntType; defaultValue = 0 }, navArgument("account") { type = NavType.LongType; defaultValue = -1L })) {
                val a = it.arguments!!
                SpendScreen(vm, state, nav, a.getLong("id").takeIf { v -> v > 0 }, dev.gourav.hisab.core.Span.valueOf(a.getString("span")!!), a.getInt("back"), a.getLong("account").takeIf { v -> v >= 0 })
            }
            composable("review") { Review(vm, state) { nav.popBackStack() } }
            composable("tx/{id}", id) { EditTx(vm, state, it.arguments!!.getLong("id")) { nav.popBackStack() } }
            composable("budget/{id}", id) { EditBudget(vm, state, it.arguments!!.getLong("id")) { nav.popBackStack() } }
            composable("bill/{id}", id) { EditBill(vm, state, it.arguments!!.getLong("id")) { nav.popBackStack() } }
            composable("account/{id}", id) { EditAccount(vm, state, it.arguments!!.getLong("id")) { nav.popBackStack() } }
            composable("category/{id}", id) { EditCategory(vm, state, it.arguments!!.getLong("id")) { nav.popBackStack() } }
            composable("rule/{id}", id) { EditRule(vm, state, it.arguments!!.getLong("id")) { nav.popBackStack() } }
            composable("settings") { SettingsHome(state, nav) }
            composable("settings/look") { LookSettings(vm, state, nav) }
            composable("settings/money") { MoneySettings(vm, state, nav) }
            composable("settings/home") { HomeSettings(vm, state, nav) }
            composable("settings/sync") { SyncSettings(vm, state, nav) }
            composable("settings/alerts") { AlertSettings(vm, state, nav) }
            composable("settings/privacy") { PrivacySettings(vm, state, nav) }
            composable("settings/backup") { BackupSettings(vm, nav) }
            composable("accounts") { Accounts(vm, state, nav) }
            composable("categories") { CategoriesScreen(vm, state, nav) }
            composable("rules") { Rules(state, nav) }
        }
    }

    busy?.let { label ->
        AlertDialog({}, {}, text = {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) { CircularProgressIndicator(); Text(label, style = MaterialTheme.typography.bodyLarge) }
        })
    }
    locked?.let { (uri, wrong) ->
        var password by remember(uri) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { vm.locked.value = null }, title = { Text("This statement is locked", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Your bank's email says what the password is. It is often your customer ID, or part of your name and birth date. Hisab doesn't keep it.")
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, isError = wrong, visualTransformation = PasswordVisualTransformation(),
                        supportingText = if (wrong) { { Text("That password didn't open it.") } } else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                }
            },
            confirmButton = { TextButton({ vm.openFile(uri, password, review) }, enabled = password.isNotEmpty()) { Text("Open") } }, dismissButton = { TextButton({ vm.locked.value = null }) { Text("Cancel") } },
        )
    }
}
