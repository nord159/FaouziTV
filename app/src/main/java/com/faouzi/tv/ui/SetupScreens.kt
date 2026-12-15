package com.faouzi.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Tags
import kotlinx.coroutines.launch

@Composable
private fun SetupFrame(title: String, subtitle: String, buttons: @Composable () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
        Text(title, color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = C.dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
fun LanguagesScreen(s: Screen.Languages, nav: Nav) {
    val app = FaouziApp.instance
    val detected = remember(app.catalog.version) { app.catalog.detectedLanguages() }
    var selected by remember { mutableStateOf(app.store.languages) }
    fun done() {
        app.store.languages = selected
        if (s.firstRun) nav.reset(Screen.Genres(firstRun = true)) else nav.pop()
    }
    SetupFrame(
        if (s.firstRun) "Bienvenue ! Choisis tes langues" else "Langues de l'accueil",
        "Seules ces langues sont mises en avant (accueil, bannière, « Pour toi »). Rien n'est supprimé : le reste reste dans « Toutes les catégories » et la recherche.",
        buttons = { TvButton(if (s.firstRun) "Continuer ›" else "Enregistrer", { done() }, Modifier.remembered(s.focus, "ok", initial = true), primary = true) },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(detected, key = { it.first }) { (code, count) ->
                val label = Tags.langNames[code] ?: code
                CheckRow(
                    if (code.isEmpty()) label else "$label ($code)", selected.contains(code),
                    { selected = if (selected.contains(code)) selected - code else selected + code },
                    Modifier.remembered(s.focus, "l:$code"), sub = "$count cat.",
                )
            }
        }
    }
}

@Composable
fun GenresScreen(s: Screen.Genres, nav: Nav) {
    val app = FaouziApp.instance
    var selected by remember { mutableStateOf(app.store.genres) }
    fun done() {
        app.store.genres = selected
        if (s.firstRun) {
            app.store.onboardingDone = true
            nav.reset(Screen.Main(Screen.TAB_HOME))
        } else nav.pop()
    }
    SetupFrame(
        if (s.firstRun) "Tes genres préférés" else "Genres préférés",
        "Ils servent à la bannière et à la rangée « Pour toi ». Ce que tu regardes plus de 10 minutes affine ensuite les suggestions.",
        buttons = { TvButton(if (s.firstRun) "Terminer ›" else "Enregistrer", { done() }, Modifier.remembered(s.focus, "ok", initial = true), primary = true) },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(Tags.genres, key = { it.id }) { g ->
                CheckRow(
                    g.label, selected.contains(g.id),
                    { selected = if (selected.contains(g.id)) selected - g.id else selected + g.id },
                    Modifier.remembered(s.focus, "g:${g.id}"),
                )
            }
        }
    }
}

@Composable
fun HiddenScreen(s: Screen.Hidden, nav: Nav) {
    val app = FaouziApp.instance
    val cats = remember(app.catalog.version) { app.catalog.categories(s.type) }
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    val hidden = app.store.hiddenCategories
    // En quittant : une catégorie réaffichée voit ses titres rechargés (ils ne sont pas gardés en mémoire quand masqués)
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { if (s.type != ContentType.LIVE) app.scope.launch { try { app.catalog.reloadIfUnhidden() } catch (_: Exception) { } } }
    }
    val title = when (s.type) {
        ContentType.LIVE -> "Catégories TV"
        ContentType.MOVIE -> "Catégories films"
        ContentType.SERIES -> "Catégories séries"
    }
    SetupFrame(
        "Masquer des catégories — $title",
        "Coche les catégories à masquer. Elles disparaissent des listes (tu peux les réafficher ici).",
        buttons = {
            TvButton("Terminé", { nav.pop() }, Modifier.remembered(s.focus, "ok", initial = true), primary = true)
            TvButton("Tout réafficher", { app.store.hiddenCategories = hidden.filter { !it.startsWith("${s.type.key}:") }.toSet() })
        },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(cats.distinctBy { it.key }, key = { it.key }) { c ->
                val isHidden = hidden.contains(c.key)
                CheckRow(
                    c.name, isHidden,
                    { app.store.hiddenCategories = if (isHidden) hidden - c.key else hidden + c.key },
                    Modifier.remembered(s.focus, c.key),
                )
            }
        }
    }
}

/** Réglages → Synchronisation entre Fire TV : jeton GitHub (droit « gist » seulement) saisi depuis le téléphone. */
@Composable
fun SyncSetupScreen(s: Screen.SyncSetup, nav: Nav) {
    val app = FaouziApp.instance
    val store = app.store
    @Suppress("UNUSED_VARIABLE") val rev = store.revision
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val active = store.syncToken.isNotBlank()
    fun syncNow() {
        if (busy) return
        busy = true
        scope.launch {
            com.faouzi.tv.data.Sync.sync(store)
            busy = false
            nav.toast = com.faouzi.tv.data.Sync.status.ifEmpty { "Synchronisé ✓" }
        }
    }
    val form = remember {
        com.faouzi.tv.util.PhoneForm(
            "Synchronisation",
            "Colle ici le jeton GitHub (il commence par ghp_). Il sert seulement à ranger Ma liste et la reprise de lecture dans un coffre privé.",
            listOf(com.faouzi.tv.util.PhoneForm.Field("token", "Jeton GitHub (droit « gist » seulement)", password = true)),
        ) { v ->
            val token = v["token"].orEmpty().trim()
            if (token.isEmpty()) "Colle le jeton avant d'envoyer."
            else com.faouzi.tv.data.Sync.checkToken(token) ?: run {
                app.scope.launch {
                    store.syncGistId = ""
                    store.syncToken = token
                    busy = true
                    com.faouzi.tv.data.Sync.sync(store)
                    busy = false
                    nav.toast = com.faouzi.tv.data.Sync.status.ifEmpty { "Synchronisation activée ✓" }
                }
                null
            }
        }
    }
    val last = if (store.lastSync > 0) java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE).format(java.util.Date(store.lastSync)) else null
    val state = when {
        busy -> "Synchronisation en cours…"
        !active -> "Désactivée."
        com.faouzi.tv.data.Sync.status.isNotEmpty() -> com.faouzi.tv.data.Sync.status
        last != null -> "Activée · dernière synchro à $last"
        else -> "Activée."
    }
    SetupFrame(
        "Synchronisation entre Fire TV",
        "Ma liste, favoris, épisodes vus et reprise de lecture identiques sur toutes tes Fire TV. Ton abonnement n'est jamais envoyé.",
        buttons = {
            if (active) {
                TvButton("Synchroniser maintenant", { syncNow() }, Modifier.remembered(s.focus, "now", initial = true), primary = true)
                TvButton("Désactiver sur cette Fire TV", { store.syncToken = ""; store.syncGistId = ""; store.lastSync = 0; nav.toast = "Synchronisation désactivée" })
                TvButton("Retour", { nav.pop() })
            } else {
                TvButton("Retour", { nav.pop() }, Modifier.remembered(s.focus, "back", initial = true), primary = true)
            }
        },
    ) {
        Text("État : $state", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
        if (!active) {
            Text(
                "À faire une seule fois (sur le téléphone) :\n" +
                    "1. Va sur github.com → Settings → Developer settings → Personal access tokens → Tokens (classic)\n" +
                    "2. Generate new token (classic) → Expiration : No expiration → coche seulement « gist »\n" +
                    "3. Generate token → copie le jeton\n" +
                    "4. Scanne ce QR code et colle le jeton. Fais pareil sur l'autre Fire TV avec le même jeton.",
                color = C.dim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(bottom = 16.dp),
            )
            com.faouzi.tv.ui.PhoneQrPanel(form, "Scanne avec ton téléphone (même Wi-Fi) et colle le jeton GitHub.")
        } else {
            Text(
                "Pour l'ajouter sur une autre Fire TV : Réglages → Synchronisation entre Fire TV, puis le même jeton.",
                color = C.dim, fontSize = 14.sp,
            )
        }
    }
}

/** Réglages → Titres et résumés en français : clé TMDB saisie depuis le téléphone (jamais dans le code). */
@Composable
fun TmdbSetupScreen(s: Screen.TmdbSetup, nav: Nav) {
    val app = FaouziApp.instance
    val store = app.store
    @Suppress("UNUSED_VARIABLE") val rev = store.revision
    val active = store.tmdbKey.isNotBlank()
    val form = remember {
        com.faouzi.tv.util.PhoneForm(
            "Titres en français",
            "Colle ici ta clé TMDB (le « jeton d'accès en lecture », très long, ou la « clé d'API »).",
            listOf(com.faouzi.tv.util.PhoneForm.Field("key", "Clé TMDB", password = true)),
        ) { v ->
            val key = v["key"].orEmpty().trim()
            if (key.isEmpty()) "Colle la clé avant d'envoyer."
            else com.faouzi.tv.data.Tmdb.checkKey(key) ?: run {
                app.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    store.tmdbKey = key
                    app.catalog.clearInfoCache()
                    nav.toast = "Titres en français activés ✓"
                }
                null
            }
        }
    }
    SetupFrame(
        "Titres et résumés en français",
        "Sur la fiche et le bandeau, le titre et le résumé viennent de TMDB, en français quand ils existent. Sinon, ceux du fournisseur.",
        buttons = {
            if (active) {
                TvButton("Désactiver", { store.tmdbKey = ""; app.catalog.clearInfoCache(); nav.toast = "Titres en français désactivés" }, Modifier.remembered(s.focus, "off", initial = true))
                TvButton("Retour", { nav.pop() }, primary = true)
            } else {
                TvButton("Retour", { nav.pop() }, Modifier.remembered(s.focus, "back", initial = true), primary = true)
            }
        },
    ) {
        Text("État : " + if (active) "Activé." else "Désactivé.", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
        if (!active) {
            Text(
                "À faire une seule fois (sur le téléphone) :\n" +
                    "1. Va sur themoviedb.org → Paramètres (Settings) → API\n" +
                    "2. Copie le « Jeton d'accès en lecture » (API Read Access Token)\n" +
                    "3. Scanne ce QR code et colle la clé.",
                color = C.dim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(bottom = 16.dp),
            )
            com.faouzi.tv.ui.PhoneQrPanel(form, "Scanne avec ton téléphone (même Wi-Fi) et colle la clé TMDB.")
        }
    }
}

/** Réglages → Sous-titres français : clé d'API et compte OpenSubtitles saisis depuis le téléphone (jamais dans le code). */
@Composable
fun SubsSetupScreen(s: Screen.SubsSetup, nav: Nav) {
    val app = FaouziApp.instance
    val store = app.store
    @Suppress("UNUSED_VARIABLE") val rev = store.revision
    val active = store.subsReady
    val form = remember {
        com.faouzi.tv.util.PhoneForm(
            "Sous-titres français",
            "Colle ta clé d'API OpenSubtitles, puis ton identifiant et ton mot de passe OpenSubtitles.",
            listOf(
                com.faouzi.tv.util.PhoneForm.Field("key", "Clé d'API (API key)", password = true),
                com.faouzi.tv.util.PhoneForm.Field("user", "Identifiant OpenSubtitles (username)"),
                com.faouzi.tv.util.PhoneForm.Field("pass", "Mot de passe OpenSubtitles", password = true),
            ),
        ) { v ->
            val key = v["key"].orEmpty().trim(); val user = v["user"].orEmpty().trim(); val pass = v["pass"].orEmpty()
            if (key.isEmpty() || user.isEmpty() || pass.isEmpty()) "Remplis les 3 cases avant d'envoyer."
            else com.faouzi.tv.data.Subs.check(key, user, pass) ?: run {
                app.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    store.subsUser = user; store.subsPass = pass; store.subsKey = key
                    nav.toast = "Sous-titres français activés ✓"
                }
                null
            }
        }
    }
    SetupFrame(
        "Sous-titres français pour la VO",
        "Quand un film ou un épisode est en VO sans sous-titres français, l'appli en cherche sur OpenSubtitles et les ajoute toute seule. Compte gratuit : 20 par jour (déjà téléchargés = gratuits).",
        buttons = {
            if (active) {
                TvButton("Désactiver", { store.subsKey = ""; store.subsUser = ""; store.subsPass = ""; nav.toast = "Sous-titres OpenSubtitles désactivés" }, Modifier.remembered(s.focus, "off", initial = true))
                TvButton("Retour", { nav.pop() }, primary = true)
            } else {
                TvButton("Retour", { nav.pop() }, Modifier.remembered(s.focus, "back", initial = true), primary = true)
            }
        },
    ) {
        Text("État : " + if (active) "Activé (compte ${store.subsUser})." else "Désactivé.", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
        if (!active) {
            Text(
                "À faire une seule fois (sur le téléphone) :\n" +
                    "1. Crée un compte gratuit sur opensubtitles.com (Sign up)\n" +
                    "2. Va sur opensubtitles.com/consumers → « Nouveau consommateur » (New consumer), donne un nom (ex. FaouziTV), puis copie la clé (API key)\n" +
                    "3. Scanne ce QR code et colle la clé, ton identifiant et ton mot de passe.",
                color = C.dim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(bottom = 16.dp),
            )
            com.faouzi.tv.ui.PhoneQrPanel(form, "Scanne avec ton téléphone (même Wi-Fi).")
        }
    }
}

/** Réglages › Ordre des catégories : OK pour prendre une catégorie, ↑ ↓ pour la déplacer, OK pour la poser. */
@Composable
fun ReorderScreen(s: Screen.Reorder, nav: Nav) {
    val app = FaouziApp.instance
    val live = s.kind == "live"
    val base = remember {
        if (live) liveMainGroups() else com.faouzi.tv.data.HomeBuilder.genreRows.filter { it.first != "fantastique" }
    }
    var rows by remember { mutableStateOf(com.faouzi.tv.util.OrderList.apply(base, app.store.order(s.kind)) { it.first }) }
    var picked by remember { mutableStateOf(-1) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Garder la catégorie déplacée visible
    androidx.compose.runtime.LaunchedEffect(picked, rows) {
        if (picked >= 0) {
            val vis = listState.layoutInfo.visibleItemsInfo
            if (vis.isNotEmpty() && (picked <= vis.first().index || picked >= vis.last().index)) listState.animateScrollToItem((picked - 3).coerceAtLeast(0))
        }
    }
    fun save() = app.store.setOrder(s.kind, rows.map { it.first })
    androidx.activity.compose.BackHandler(enabled = picked >= 0) { picked = -1 }
    SetupFrame(
        if (live) "Ordre des catégories du Direct" else "Ordre des genres (films et séries)",
        "OK sur une catégorie pour la prendre, ↑ ↓ pour la déplacer, puis OK pour la poser.",
        buttons = {
            TvButton("Terminé", { save(); nav.pop() }, Modifier.remembered(s.focus, "ok", initial = true), primary = true)
            TvButton("Ordre d'origine", {
                app.store.setOrder(s.kind, emptyList()); rows = base; picked = -1
                nav.toast = "Ordre d'origine remis"
            })
        },
    ) {
        androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxWidth(0.6f),
        ) {
            items(rows.size, key = { rows[it].first }) { i ->
                val (_, label) = rows[i]
                val isPicked = picked == i
                CheckRow(
                    "${i + 1}.  $label" + if (isPicked) "   ↕ déplace avec ↑ ↓" else "",
                    isPicked,
                    { picked = if (isPicked) -1 else i; if (isPicked) save() },
                    Modifier.onPreviewKeyEvent { e ->
                        if (picked != i || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val delta = when (e.nativeKeyEvent.keyCode) {
                            android.view.KeyEvent.KEYCODE_DPAD_UP -> -1
                            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1
                            else -> return@onPreviewKeyEvent false
                        }
                        // L'élément garde le focus en changeant de place (clé stable dans la liste)
                        val (moved, to) = com.faouzi.tv.util.OrderList.move(rows, i, delta)
                        rows = moved; picked = to
                        true
                    },
                )
            }
        }
    }
}
