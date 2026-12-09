package com.faouzi.tv.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.faouzi.tv.BuildConfig
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.XtreamApi
import com.faouzi.tv.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {

    private val nav = Nav()

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        dumpHeapIfAsked(intent)
        takeWatchNextLink(intent)
        // Appli déjà prête : on ouvre la fiche tout de suite (sinon l'écran de chargement s'en charge)
        val top = nav.top
        if (top !is Screen.Loading && top !is Screen.Login && FaouziApp.instance.catalog.vodReady) openPending(nav)
    }

    /** Lien de la rangée « À suivre » de Google TV (faouzitv://continue/movie:123). */
    private fun takeWatchNextLink(i: android.content.Intent?) {
        com.faouzi.tv.tv.WatchNext.keyOf(i?.data)?.let { FaouziApp.instance.pendingOpen = it }
    }

    /**
     * Diagnostic mémoire (via ADB seulement) : `am start -n com.faouzi.tv/.ui.MainActivity --ez dumpheap true`
     * écrit un instantané de la mémoire dans Android/data/com.faouzi.tv/files/heap.hprof.
     */
    private fun dumpHeapIfAsked(i: android.content.Intent?) {
        if (i?.getBooleanExtra("dumpheap", false) != true) return
        val f = java.io.File(getExternalFilesDir(null) ?: return, "heap.hprof")
        Thread {
            try { android.os.Debug.dumpHprofData(f.absolutePath); android.util.Log.i("FaouziTV", "Heap écrit : $f") }
            catch (e: Exception) { android.util.Log.w("FaouziTV", "dumpheap", e) }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dumpHeapIfAsked(intent)
        takeWatchNextLink(intent)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val app = FaouziApp.instance
        Nav.current = nav
        if (nav.stack.isEmpty()) {
            if (app.store.credentials == null) nav.reset(Screen.Login()) else nav.reset(Screen.Loading(false))
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = C.accent, background = C.bg, surface = C.surface)) {
                val base = androidx.compose.ui.platform.LocalDensity.current
                val scale = app.store.uiScale
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, base.fontScale * scale)
                ) { AppRoot(nav) }
            }
        }
    }

    // Synchro entre Fire TV : en ouvrant l'app et en la quittant (mise en veille, bouton Accueil)
    override fun onStart() {
        super.onStart()
        val app = FaouziApp.instance
        app.scope.launch { com.faouzi.tv.data.Sync.sync(app.store) }
    }

    override fun onStop() {
        super.onStop()
        val app = FaouziApp.instance
        app.scope.launch { com.faouzi.tv.data.Sync.sync(app.store) }
        // « Continuer à regarder » mis à jour sur l'écran d'accueil de Google TV en quittant l'appli
        val ctx = applicationContext
        app.scope.launch(Dispatchers.IO) { com.faouzi.tv.tv.WatchNext.sync(ctx, app.store) }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) FaouziApp.instance.live.release()
    }

    /** Rafraîchissement silencieux du catalogue s'il date de plus de 24 h. */
    fun backgroundRefreshIfOld() {
        val app = FaouziApp.instance
        if (System.currentTimeMillis() - app.store.lastRefresh < 24 * 3600_000L) return
        lifecycleScope.launch {
            // Pas au lancement : on laisse la dernière chaîne démarrer et se stabiliser (2 min) avant de télécharger
            delay(120_000)
            try { app.catalog.refresh() } catch (_: Exception) { }
        }
    }
}

@Composable
fun AppRoot(nav: Nav) {
    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }
    val holder = rememberSaveableStateHolder()
    // Filet de sécurité : si plus rien n'a le focus (élément disparu sous la télécommande), on le redonne
    // à l'élément mémorisé de l'écran, sinon à son premier élément, sinon au premier élément venu.
    var rootHasFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(rootHasFocus, nav.top?.id) {
        if (rootHasFocus) return@LaunchedEffect
        delay(400)
        val t = nav.top ?: return@LaunchedEffect
        // Lecteur, plein écran TV et chargement gèrent leur focus eux-mêmes
        if (t is Screen.Player || t is Screen.LiveFull || t is Screen.Loading) return@LaunchedEffect
        val mem = if (t is Screen.Main) t.tabFocus[t.tab] else t.focus
        android.util.Log.d("FaouziTV", "Focus perdu sur ${t.javaClass.simpleName} : retour à ${mem.key}")
        mem.request(mem.key)
        delay(1200)
        android.util.Log.d("FaouziTV", "Focus toujours perdu : premier élément")
        try { focusManager.moveFocus(FocusDirection.Next) } catch (_: Exception) { }
    }
    Box(
        Modifier.fillMaxSize().background(C.bg).onFocusChanged { rootHasFocus = it.hasFocus }
            // Touche « TV » des télécommandes de téléviseur (TCL…) : retour direct sur la dernière chaîne, en plein écran
            .onPreviewKeyEvent { e ->
                if (e.nativeKeyEvent.keyCode != android.view.KeyEvent.KEYCODE_TV) return@onPreviewKeyEvent false
                if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && nav.top !is Screen.LiveFull && nav.top !is Screen.Loading && nav.top !is Screen.Player) {
                    val app = FaouziApp.instance
                    nav.reset(Screen.Main(Screen.TAB_LIVE), Screen.LiveFull(app.store.lastLiveGroup.ifBlank { "all" }))
                }
                true
            }
            .focusGroup()
    ) {
        val top = nav.top
        if (top != null) {
            key(top.id) {
                holder.SaveableStateProvider(top.id) { ScreenContent(top, nav) }
            }
        }
        // Jamais par-dessus la TV ou un film : la fenêtre attend le retour sur l'écran principal
        if (top is Screen.Main) nav.update?.let { UpdateDialog(it, nav) }
        CrashReport()
        FennecsAlertOverlay()
        SleepTimerOverlay()
        nav.toast?.let { msg ->
            LaunchedEffect(msg) { delay(3500); nav.toast = null }
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Color(0xEE26262F)).padding(horizontal = 20.dp, vertical = 10.dp)
            ) { Text(msg, color = C.text, fontSize = 15.sp) }
        }
    }
    // Fennecs : buts / passes des joueurs algériens pendant que l'appli est ouverte
    LaunchedEffect(Unit) { com.faouzi.tv.data.Fennecs.run() }
    LaunchedEffect(Unit) {
        delay(6000)
        Updater.check()?.let { nav.update = it }
        com.faouzi.tv.data.TopCharts.refresh(FaouziApp.instance.filesDir)
    }
    // Synchro régulière pendant qu'on regarde (reprise de lecture à jour sur l'autre Fire TV)
    LaunchedEffect(Unit) {
        while (true) {
            delay(5 * 60_000L)
            com.faouzi.tv.data.Sync.sync(FaouziApp.instance.store)
        }
    }
}

@Composable
fun ScreenContent(s: Screen, nav: Nav) {
    when (s) {
        is Screen.Loading -> LoadingScreen(s, nav)
        is Screen.Login -> LoginScreen(nav)
        is Screen.Onboarding -> LanguagesScreen(Screen.Languages(true), nav)
        is Screen.Languages -> LanguagesScreen(s, nav)
        is Screen.Genres -> GenresScreen(s, nav)
        is Screen.Hidden -> HiddenScreen(s, nav)
        is Screen.SyncSetup -> SyncSetupScreen(s, nav)
        is Screen.TmdbSetup -> TmdbSetupScreen(s, nav)
        is Screen.SubsSetup -> SubsSetupScreen(s, nav)
        is Screen.Cast -> CastScreen(s, nav)
        is Screen.Main -> MainScreen(s, nav)
        is Screen.CategoryGrid -> CategoryGridScreen(s, nav)
        is Screen.BrowseGrid -> BrowseGridScreen(s, nav)
        is Screen.AllCategories -> AllCategoriesScreen(s, nav)
        is Screen.MovieDetail -> MovieDetailScreen(s, nav)
        is Screen.SeriesDetail -> SeriesDetailScreen(s, nav)
        is Screen.Player -> PlayerScreen(s, nav)
        is Screen.LiveFull -> LiveFullScreen(s, nav)
    }
}

/** Écran affiché après connexion : charge le catalogue (cache ou serveur). */
@Composable
fun LoadingScreen(s: Screen.Loading, nav: Nav) {
    val app = FaouziApp.instance
    val context = LocalContext.current
    var step by remember { mutableStateOf("Chargement du catalogue…") }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    // Chaîne relancée au démarrage : son image s'affiche en plein écran pendant qu'on lit la liste
    var bootCh by remember { mutableStateOf<com.faouzi.tv.data.LiveChannel?>(null) }
    val surfaceReady = remember { kotlinx.coroutines.CompletableDeferred<Unit>() }
    LaunchedEffect(attempt) {
        error = null
        try {
            app.catalog.setCredentials(app.store.credentials)
            val fromServer = s.forceRefresh || !app.catalog.hasCache()
            if (fromServer || !app.store.onboardingDone) {
                if (fromServer) {
                    try {
                        app.catalog.refresh { step = it }
                        app.catalog.refreshWarning?.let { nav.toast = it; app.catalog.refreshWarning = null }
                    } catch (e: Exception) {
                        // Fournisseur injoignable : on continue avec la liste déjà enregistrée
                        if (!app.catalog.hasCache()) throw e
                        nav.toast = "Fournisseur injoignable : liste enregistrée utilisée"
                        app.catalog.load()
                    }
                } else app.catalog.load()
            } else {
                // Ouverture rapide, comme TiviMate : la dernière chaîne démarre tout de suite (le flux se charge
                // pendant qu'on lit la liste des chaînes), puis les chaînes, puis films et séries en arrière-plan
                val snap = if (app.store.onboardingDone && !app.liveBootFailed && app.pendingOpen == null) app.store.lastLiveSnapshot else null
                if (snap != null) {
                    app.store.liveBootPending = true
                    // L'écran vidéo d'abord, puis le flux : sinon le son arrive mais l'image reste noire
                    bootCh = snap
                    withTimeoutOrNull(1500) { surfaceReady.await() }
                    app.live.play(snap)
                }
                app.catalog.loadLive()
                // Chaîne disparue de la liste du fournisseur : on coupe, l'Accueil s'ouvre normalement
                if (snap != null && app.catalog.channel(snap.id) == null) { app.live.stop(); app.store.liveBootPending = false; bootCh = null }
                val act = context as? MainActivity
                app.scope.launch {
                    // Accueil / Films / Séries du dernier lancement : affichés tout de suite, le catalogue se lit derrière
                    try { withContext(Dispatchers.IO) { app.home.loadDisk() } } catch (_: Exception) { }
                    try { app.catalog.loadVod() } catch (_: Exception) { }
                    // Films et Séries préparés pendant que tu regardes la TV : les onglets s'ouvrent tout de suite
                    try { app.home.prewarm() } catch (_: Exception) { }
                    act?.backgroundRefreshIfOld()
                }
            }
            // Date de fin de l'abonnement (affichée dans Réglages)
            app.scope.launch {
                val exp = withContext(Dispatchers.IO) { app.catalog.api?.expiry() }
                if (exp != null && exp > 0) {
                    app.store.expiry = exp
                    // Prévenir (une fois par jour) quand l'abonnement se termine dans moins de 5 jours
                    val left = exp * 1000 - System.currentTimeMillis()
                    val today = (System.currentTimeMillis() / 86_400_000L).toInt()
                    val sp = app.getSharedPreferences("alerts", android.content.Context.MODE_PRIVATE)
                    if (left in 0 until 5 * 86_400_000L && sp.getInt("expiryWarned", -1) != today) {
                        sp.edit().putInt("expiryWarned", today).apply()
                        delay(12_000)
                        val d = java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.FRANCE).format(java.util.Date(exp * 1000))
                        nav.toast = "⚠️ Ton abonnement TV se termine $d : pense à le renouveler"
                    }
                }
            }
            if (!app.store.onboardingDone) {
                nav.reset(Screen.Languages(firstRun = true))
            } else if (app.pendingOpen != null) {
                // Ouvert depuis la rangée « À suivre » de Google TV : la fiche, dès que les films et séries sont lus
                step = "Ouverture…"
                withTimeoutOrNull(90_000) { while (!app.catalog.vodReady) delay(200) }
                nav.reset(Screen.Main(Screen.TAB_HOME))
                openPending(nav)
            } else {
                val last = app.catalog.channel(app.store.lastLiveChannel)
                if (last != null && !app.liveBootFailed) {
                    // Effacé après 15 s : s'il reste au prochain lancement, ce démarrage a planté
                    app.store.liveBootPending = true
                    app.scope.launch { delay(15_000); app.store.liveBootPending = false }
                    nav.reset(Screen.Main(Screen.TAB_LIVE), Screen.LiveFull(app.store.lastLiveGroup.ifBlank { "all" }))
                } else {
                    nav.reset(Screen.Main(Screen.TAB_HOME))
                    if (last != null) nav.toast = "FaouziTV s'est arrêtée au dernier lancement : ta dernière chaîne n'a pas été relancée"
                    app.liveBootFailed = false // une seule fois : le prochain lancement rouvre la chaîne
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            bootCh = null
            error = "Impossible de charger la liste : ${e.message ?: e.javaClass.simpleName}"
        }
    }
    val boot = bootCh
    if (boot != null && error == null) {
        // Comme TiviMate : l'image de la dernière chaîne tout de suite, la liste des chaînes se lit derrière
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VideoSurface(app.live.player, Modifier.fillMaxSize(), onSurfaceReady = { surfaceReady.complete(Unit) })
            Row(
                Modifier.align(Alignment.TopEnd).padding(24.dp).clip(RoundedCornerShape(8.dp))
                    .background(Color(0xAA000000)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(boot.name, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Text("Chargement des chaînes…", color = C.dim, fontSize = 13.sp)
            }
        }
        return
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Logo(40)
        Spacer(Modifier.height(24.dp))
        val err = error
        if (err == null) {
            Text(step, color = C.dim, fontSize = 16.sp)
        } else {
            Text(err, color = C.text, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 80.dp))
            Spacer(Modifier.height(16.dp))
            val fr = remember { FocusRequester() }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Réessayer", { attempt++ }, Modifier.focusRequester(fr), primary = true)
                TvButton("Changer de compte", { nav.reset(Screen.Login()) })
            }
            LaunchedEffect(Unit) { delay(50); try { fr.requestFocus() } catch (_: Exception) { } }
        }
    }
}

@Composable
fun Logo(size: Int) {
    Row {
        Text("Faouzi", color = C.text, fontSize = size.sp, fontWeight = FontWeight.Black)
        Text("TV", color = C.accent, fontSize = size.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
fun LoginScreen(nav: Nav) {
    val app = FaouziApp.instance
    val old = app.store.credentials
    // Retour : on garde le compte déjà enregistré au lieu de rester bloqué ici
    if (old != null) androidx.activity.compose.BackHandler { nav.reset(Screen.Loading(false)) }
    var server by remember { mutableStateOf(old?.server ?: "") }
    var user by remember { mutableStateOf(old?.user ?: "") }
    // Mot de passe déjà rempli : revenir ici par erreur ne demande pas de tout retaper
    var pass by remember { mutableStateOf(old?.pass ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val first = remember { FocusRequester() }

    fun loggedIn(creds: com.faouzi.tv.data.Credentials) {
        // Autre fournisseur seulement : on repart de zéro. Même serveur (autre code d'abonnement) : on garde
        // favoris, reprise et réglages
        if (old != null && old.server != creds.server) app.store.clearAccount()
        app.store.credentials = creds
        app.catalog.setCredentials(creds)
        nav.reset(Screen.Loading(forceRefresh = true))
    }

    fun submit() {
        if (busy) return
        val creds = XtreamApi.parseInput(server, user, pass)
        if (creds.user.isBlank() || creds.pass.isBlank() || server.isBlank()) { error = "Remplis les trois champs."; return }
        busy = true; error = null
        scope.launch {
            val err = withContext(Dispatchers.IO) { XtreamApi(creds).checkLogin() }
            busy = false
            if (err != null) { error = err; return@launch }
            loggedIn(creds)
        }
    }

    // Saisie depuis le téléphone : la vérification se fait ici, puis on continue comme avec la télécommande
    val phoneForm = remember {
        com.faouzi.tv.util.PhoneForm(
            title = "Connexion",
            intro = "Entre les infos de ton abonnement (copier-coller possible). Elles sont envoyées à la Fire TV par ton Wi-Fi, sans passer par internet.",
            fields = listOf(
                com.faouzi.tv.util.PhoneForm.Field("server", "Serveur (URL) ou lien M3U complet", value = old?.server ?: ""),
                com.faouzi.tv.util.PhoneForm.Field("user", "Nom d'utilisateur", value = old?.user ?: ""),
                com.faouzi.tv.util.PhoneForm.Field("pass", "Mot de passe", password = true),
            ),
        ) { v ->
            val creds = XtreamApi.parseInput(v["server"].orEmpty(), v["user"].orEmpty(), v["pass"].orEmpty())
            if (creds.user.isBlank() || creds.pass.isBlank() || creds.server.isBlank()) "Remplis les trois champs (ou colle le lien M3U complet)."
            else XtreamApi(creds).checkLogin() ?: run { scope.launch { loggedIn(creds) }; null }
        }
    }

    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = C.text, unfocusedTextColor = C.text,
        focusedBorderColor = C.accent, unfocusedBorderColor = C.dim,
        focusedLabelColor = C.accent, unfocusedLabelColor = C.dim, cursorColor = C.accent,
    )
    Row(Modifier.fillMaxSize().padding(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Logo(44)
            Spacer(Modifier.height(12.dp))
            Text("Connexion à ton compte Xtream Codes", color = C.text, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                "Les identifiants restent uniquement sur cette Fire TV.\n\nServeur : l'adresse donnée par ton fournisseur, par ex. http://monserveur.com:8080\nTu peux aussi coller le lien M3U complet (get.php?username=…) : utilisateur et mot de passe seront remplis tout seuls.",
                color = C.dim, fontSize = 13.sp,
            )
            Spacer(Modifier.height(16.dp))
            PhoneQrPanel(phoneForm, "Plus simple : scanne avec ton téléphone (même Wi-Fi) et remplis les champs là-bas.")
        }
        Spacer(Modifier.width(40.dp))
        Column(Modifier.weight(1f)) {
            OutlinedTextField(
                server, { server = it }, label = { Text("Serveur (URL)") }, singleLine = true, colors = colors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth().focusRequester(first),
            )
            OutlinedTextField(
                user, { user = it }, label = { Text("Nom d'utilisateur") }, singleLine = true, colors = colors,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            OutlinedTextField(
                pass, { pass = it }, label = { Text("Mot de passe") }, singleLine = true, colors = colors,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(if (busy) "Connexion…" else "Se connecter", { submit() }, primary = true)
                if (old != null) TvButton("Garder mon compte actuel", { nav.reset(Screen.Loading(false)) })
            }
            error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
        }
    }
    LaunchedEffect(Unit) { delay(100); try { first.requestFocus() } catch (_: Exception) { } }
}

/** QR code vers le formulaire servi par la Fire TV (le serveur s'arrête en quittant l'écran). */
@Composable
fun PhoneQrPanel(form: com.faouzi.tv.util.PhoneForm, hint: String) {
    var url by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(form) {
        url = withContext(Dispatchers.IO) { form.start() }
        failed = url == null
    }
    DisposableEffect(form) { onDispose { form.stop() } }
    val img = remember(url) { url?.let { com.faouzi.tv.util.PhoneForm.qr(it) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (img != null) {
            androidx.compose.foundation.Image(img, "QR code", Modifier.size(150.dp).clip(RoundedCornerShape(6.dp)))
            Spacer(Modifier.width(16.dp))
        }
        Column {
            Text(if (failed) "QR code indisponible : connecte la Fire TV au Wi-Fi, ou remplis les champs à la télécommande." else hint, color = C.text, fontSize = 14.sp)
            url?.let { Text("Ou tape dans le navigateur du téléphone :\n$it", color = C.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
        }
    }
}

@Composable
fun UpdateDialog(info: com.faouzi.tv.update.UpdateInfo, nav: Nav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    val fr = remember { FocusRequester() }
    val progressFr = remember { FocusRequester() }
    BackHandler { nav.update = null }
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(520.dp).clip(RoundedCornerShape(12.dp)).background(C.surface).padding(28.dp).focusTrap()
        ) {
            Text("Mise à jour disponible", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Version ${info.versionName} (tu as ${BuildConfig.VERSION_NAME})", color = C.dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            if (info.notes.isNotBlank()) Text(info.notes.take(300), color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp), maxLines = 6)
            Spacer(Modifier.height(18.dp))
            val p = progress
            if (p != null) {
                // Focalisable : le focus reste dans la fenêtre pendant le téléchargement
                Text("Téléchargement… ${(p * 100).toInt()} %", color = C.text, fontSize = 15.sp, modifier = Modifier.focusRequester(progressFr).focusable())
                ProgressLine(p, Modifier.padding(top = 8.dp))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Installer", {
                        progress = 0f
                        scope.launch {
                            try {
                                val f = Updater.download(context, info) { progress = it }
                                if (!Updater.install(context, f)) {
                                    msg = "Autorise FaouziTV à installer des applis (Apps from Unknown Sources), puis réessaie."
                                }
                            } catch (e: Exception) {
                                msg = "Échec : ${e.message}"
                            }
                            progress = null
                        }
                    }, Modifier.focusRequester(fr), primary = true)
                    TvButton("Plus tard", { nav.update = null })
                }
            }
            msg?.let { Text(it, color = C.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
        }
    }
    // Bouton « Installer » au départ et de nouveau après un échec ; texte de progression pendant le téléchargement
    LaunchedEffect(progress == null) { delay(80); try { (if (progress == null) fr else progressFr).requestFocus() } catch (_: Exception) { } }
}

/** Affiche le dernier plantage (une seule fois) pour que Faouzi puisse le photographier / le signaler. */
@Composable
fun CrashReport() {
    val app = FaouziApp.instance
    // Nettoyé aussi à la lecture : un ancien rapport a pu être écrit avant ce filtre
    var text by remember { mutableStateOf(try { app.crashFile.takeIf { it.exists() }?.readText()?.let { app.scrub(it) } } catch (_: Exception) { null }) }
    val t = text ?: return
    val fr = remember { FocusRequester() }
    fun close() { app.crashFile.delete(); text = null }
    // Fenêtre à part : l'écran derrière (qui se charge en même temps) ne peut pas lui prendre le focus,
    // sinon OK ouvrirait l'affiche cachée derrière
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { close() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
    Box(Modifier.fillMaxSize().background(Color(0xEE000000)).padding(40.dp)) {
        Column(Modifier.focusTrap()) {
            Text("Oups, FaouziTV a planté la dernière fois", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Scanne le QR code (ou prends une photo) pour le signaler :", color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
            Row {
                Text(t.lines().filter { it.isNotBlank() }.take(14).joinToString("\n"), color = C.text, fontSize = 11.sp, modifier = Modifier.weight(1f))
                val qr = remember(t) { crashQr(t) }
                if (qr != null) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 16.dp)) {
                    androidx.compose.foundation.Image(qr, null, modifier = Modifier.width(220.dp).height(220.dp))
                    Text("Scanne avec ton téléphone\npour me l'envoyer", color = C.dim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            TvButton("OK", { close() }, Modifier.focusRequester(fr), primary = true)
        }
    }
    LaunchedEffect(Unit) { delay(300); try { fr.requestFocus() } catch (_: Exception) { } }
    }
}

/** QR code vers un rapport GitHub pré-rempli (sans identifiants). */
private fun crashQr(text: String): androidx.compose.ui.graphics.ImageBitmap? = try {
    val body = "```\n" + text.take(700) + "\n```"
    val url = "https://github.com/${BuildConfig.UPDATE_REPO}/issues/new?title=" +
        java.net.URLEncoder.encode("Plantage FaouziTV ${BuildConfig.VERSION_NAME}", "UTF-8") +
        "&body=" + java.net.URLEncoder.encode(body, "UTF-8")
    val m = com.google.zxing.qrcode.QRCodeWriter().encode(url, com.google.zxing.BarcodeFormat.QR_CODE, 440, 440)
    val bmp = android.graphics.Bitmap.createBitmap(m.width, m.height, android.graphics.Bitmap.Config.RGB_565)
    for (x in 0 until m.width) for (y in 0 until m.height) bmp.setPixel(x, y, if (m.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    bmp.asImageBitmap()
} catch (e: Exception) { null }

/** Ouvre la fiche choisie depuis la rangée « À suivre » de Google TV (le bouton Reprendre y a le focus). */
fun openPending(nav: Nav) {
    val key = FaouziApp.instance.pendingOpen ?: return
    FaouziApp.instance.pendingOpen = null
    val id = key.substringAfter(':').toIntOrNull() ?: return
    when (key.substringBefore(':')) {
        com.faouzi.tv.data.ContentType.MOVIE.key -> nav.push(Screen.MovieDetail(id))
        com.faouzi.tv.data.ContentType.SERIES.key -> nav.push(Screen.SeriesDetail(id))
    }
}
