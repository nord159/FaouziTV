package com.faouzi.tv.phone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.Browse
import com.faouzi.tv.data.HomeScope
import com.faouzi.tv.data.XtreamApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Accent = Color(0xFFFF7A00)
val Bg = Color(0xFF0B0B0F)
val Card = Color(0xFF1A1A22)

/** Écrans empilés (Retour = écran précédent). */
sealed class Screen {
    data object Login : Screen()
    data class Loading(val force: Boolean) : Screen()
    data object Main : Screen()
    data class Detail(val key: String) : Screen()
    data class Grid(val browse: Browse) : Screen()
    data object Search : Screen()
    data object Settings : Screen()
}

class Nav(start: Screen) {
    val stack: SnapshotStateList<Screen> = mutableStateListOf(start)
    val top: Screen get() = stack.last()
    fun go(s: Screen) { stack.add(s) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun reset(s: Screen) { stack.clear(); stack.add(s) }
}

enum class Tab(val label: String) { HOME("Accueil"), MOVIES("Films"), SERIES("Séries"), LIVE("Direct"), REMOTE("Télécommande") }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = FaouziApp.instance
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, onPrimary = Color.Black, background = Bg, surface = Bg,
                surfaceContainer = Color(0xFF15151C), secondaryContainer = Color(0xFF3A2410), onSecondaryContainer = Accent)) {
                Surface(Modifier.fillMaxSize(), color = Bg) {
                    val nav = remember { Nav(if (app.store.credentials == null) Screen.Login else Screen.Loading(false)) }
                    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
                    BackHandler(enabled = nav.stack.size > 1 || (nav.top == Screen.Main && tab != Tab.HOME)) {
                        if (!nav.back()) tab = Tab.HOME
                    }
                    when (val s = nav.top) {
                        Screen.Login -> LoginScreen(nav)
                        is Screen.Loading -> LoadingScreen(nav, s.force)
                        Screen.Main -> MainScreen(nav, tab) { tab = it }
                        is Screen.Detail -> DetailScreen(nav, s.key)
                        is Screen.Grid -> GridScreen(nav, s.browse)
                        Screen.Search -> SearchScreen(nav)
                        Screen.Settings -> SettingsScreen(nav)
                    }
                }
            }
        }
        // Mise à jour de l'appli téléphone (Release « telephone » du dépôt)
        app.scope.launch { PhoneUpdater.checkInBackground() }
    }
}

@Composable
fun LoginScreen(nav: Nav) {
    val app = FaouziApp.instance
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(app.store.credentials?.server.orEmpty()) }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("FaouziTV", color = Accent, fontSize = 34.sp, fontWeight = FontWeight.Black)
        Text("Ton abonnement IPTV (le même que sur la Fire TV). Il reste sur ce téléphone.", color = Color.LightGray)
        OutlinedTextField(server, { server = it }, label = { Text("Serveur") }, placeholder = { Text("monserveur.com:8080 ou lien get.php") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
        OutlinedTextField(user, { user = it }, label = { Text("Identifiant") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
        OutlinedTextField(pass, { pass = it }, label = { Text("Mot de passe") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done))
        error?.let { Text(it, color = Color(0xFFFF6B6B)) }
        Button(
            enabled = !busy && server.isNotBlank(),
            onClick = {
                busy = true; error = null
                scope.launch {
                    val creds = XtreamApi.parseInput(server, user, pass)
                    val err = withContext(Dispatchers.IO) { XtreamApi(creds).checkLogin() }
                    busy = false
                    if (err != null) { error = err; return@launch }
                    app.store.credentials = creds
                    app.catalog.setCredentials(creds)
                    nav.reset(Screen.Loading(true))
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (busy) "Vérification…" else "Se connecter", fontSize = 17.sp) }
    }
}

@Composable
fun LoadingScreen(nav: Nav, force: Boolean) {
    val app = FaouziApp.instance
    var step by remember { mutableStateOf("Chargement…") }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = null
        try {
            app.catalog.setCredentials(app.store.credentials)
            if (force || !app.catalog.hasCache()) {
                try {
                    app.catalog.refresh { step = it }
                } catch (e: Exception) {
                    if (!app.catalog.hasCache()) throw e
                    app.catalog.load()
                }
            } else {
                step = "Lecture de ta liste…"
                app.catalog.loadLive()
                app.scope.launch {
                    try { withContext(Dispatchers.IO) { app.home.loadDisk() } } catch (_: Exception) { }
                    try { app.catalog.loadVod() } catch (_: Exception) { }
                    // Liste du fournisseur rafraîchie en fond si elle a plus de 12 h
                    if (System.currentTimeMillis() - app.store.lastRefresh > 12 * 3600_000L) {
                        try { app.catalog.refresh() } catch (_: Exception) { }
                    }
                }
            }
            app.scope.launch {
                val exp = withContext(Dispatchers.IO) { app.catalog.api?.expiry() }
                if (exp != null) app.store.expiry = exp
            }
            nav.reset(Screen.Main)
        } catch (e: Exception) {
            error = e.message ?: "Erreur de chargement"
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(24.dp)) {
            Text("FaouziTV", color = Accent, fontSize = 34.sp, fontWeight = FontWeight.Black)
            if (error == null) {
                CircularProgressIndicator(color = Accent)
                Text(step, color = Color.LightGray)
            } else {
                Text(error!!, color = Color(0xFFFF6B6B))
                Button(onClick = { attempt++ }) { Text("Réessayer") }
                TextButton(onClick = { nav.reset(Screen.Login) }) { Text("Changer d'abonnement") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(nav: Nav, tab: Tab, onTab: (Tab) -> Unit) {
    Scaffold(
        containerColor = Bg,
        topBar = {
            TopAppBar(
                title = { Text("FaouziTV", color = Accent, fontWeight = FontWeight.Black) },
                actions = {
                    IconButton(onClick = { nav.go(Screen.Search) }) { Icon(Icons.Default.Search, "Recherche") }
                    IconButton(onClick = { nav.go(Screen.Settings) }) { Icon(Icons.Default.Settings, "Réglages") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF111117)) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab, onClick = { onTab(t) },
                        icon = {
                            Icon(when (t) {
                                Tab.HOME -> Icons.Default.Home
                                Tab.MOVIES -> Icons.Default.Movie
                                Tab.SERIES -> Icons.Default.VideoLibrary
                                Tab.LIVE -> Icons.Default.LiveTv
                                Tab.REMOTE -> Icons.Default.SettingsRemote
                            }, t.label)
                        },
                        label = { Text(t.label, fontSize = 11.sp, maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.HOME -> HomeTab(nav)
                Tab.MOVIES -> HomeFeed(nav, HomeScope.MOVIES)
                Tab.SERIES -> HomeFeed(nav, HomeScope.SERIES)
                Tab.LIVE -> LiveTab()
                Tab.REMOTE -> RemoteTab()
            }
        }
    }
}

/** Accueil avec les mêmes rubriques que la barre du haut de la Fire TV. */
@Composable
fun HomeTab(nav: Nav) {
    var scope by rememberSaveable { mutableStateOf(HomeScope.ALL) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(HomeScope.ALL to "Tout", HomeScope.KIDS to "Enfants", HomeScope.MANGA to "Mangas", HomeScope.DOCS to "Docs").forEach { (s, l) ->
                FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(l) })
            }
        }
        HomeFeed(nav, scope)
    }
}

@Composable
fun Centered(text: String, loading: Boolean = false) {
    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) CircularProgressIndicator(color = Accent)
            Text(text, color = Color.LightGray, modifier = Modifier.padding(24.dp))
        }
    }
}
