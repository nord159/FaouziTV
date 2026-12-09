package com.faouzi.tv.phone

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.Catalog
import com.faouzi.tv.data.EpgEntry
import com.faouzi.tv.data.LiveChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

// ---------------------------------------------------------------- Direct

/** Direct : groupes (favoris, récentes, thèmes, TNT…) puis chaînes avec le programme en cours. */
@Composable
fun LiveTab() {
    val app = FaouziApp.instance
    val ctx = LocalContext.current
    val ver = app.catalog.version
    val rev = app.store.revision
    var world by rememberSaveable { mutableStateOf(false) }
    var prov by rememberSaveable { mutableStateOf(false) }
    val groups = remember(ver, rev, world, prov) {
        buildList {
            when {
                world -> { add("back" to "‹ Chaînes françaises"); app.catalog.otherLiveCategories().forEach { add(it.id to it.name) } }
                prov -> { add("back" to "‹ Chaînes françaises"); app.catalog.frenchLiveCategories().forEach { add(it.id to it.cleanName) } }
                else -> {
                    if (app.store.favoriteKeys("live").isNotEmpty()) add("fav" to "★ Favoris")
                    if (app.store.recentChannels.isNotEmpty()) add("recent" to "Récentes")
                    add("all" to "Toutes")
                    val kids = app.catalog.kidsLiveCategories().isNotEmpty()
                    app.catalog.liveThemes().forEach {
                        add(it.id to it.label)
                        if (kids && it.id == "t:sport") add(Catalog.KIDS_GROUP to "Enfants")
                    }
                    if (kids && none { it.first == Catalog.KIDS_GROUP }) add(Catalog.KIDS_GROUP to "Enfants")
                    if (app.catalog.frenchLiveCategories().isNotEmpty()) add("prov" to "Catégories ›")
                    if (app.catalog.otherLiveCategories().isNotEmpty()) add("world" to "Autres pays ›")
                }
            }
        }
    }
    var group by rememberSaveable { mutableStateOf(if (app.store.favoriteKeys("live").isNotEmpty()) "fav" else "all") }
    var channels by remember { mutableStateOf<List<LiveChannel>?>(null) }
    LaunchedEffect(group, ver, rev) {
        channels = withContext(Dispatchers.Default) { try { app.catalog.channelsOf(group) } catch (_: Exception) { emptyList() } }
    }
    Column(Modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(groups, key = { it.first }) { (id, label) ->
                FilterChip(selected = id == group, label = { Text(label) }, onClick = {
                    when (id) {
                        "back" -> { world = false; prov = false; group = "all" }
                        "world" -> { world = true; app.catalog.otherLiveCategories().firstOrNull()?.let { group = it.id } }
                        "prov" -> { prov = true; app.catalog.frenchLiveCategories().firstOrNull()?.let { group = it.id } }
                        else -> group = id
                    }
                })
            }
        }
        val list = channels
        when {
            ver == 0 || list == null -> Centered("Chargement des chaînes…", loading = true)
            list.isEmpty() -> Centered("Aucune chaîne ici")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.key }) { ch ->
                    ChannelLine(ch, onFavorite = { app.store.toggleFavorite(ch.key) }) {
                        PlayerActivity.live(ctx, ch.id, list.map { it.id })
                    }
                }
            }
        }
    }
}

private val hhmm = SimpleDateFormat("HH:mm", Locale.FRANCE)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChannelLine(ch: LiveChannel, onFavorite: (() -> Unit)?, onClick: () -> Unit) {
    val app = FaouziApp.instance
    var epg by remember(ch.id) { mutableStateOf<List<EpgEntry>?>(app.catalog.cachedEpg(ch.id)) }
    LaunchedEffect(ch.id) {
        if (epg == null) { delay(350); epg = try { app.catalog.epg(ch.id) } catch (_: Exception) { emptyList() } }
    }
    val now = System.currentTimeMillis()
    val cur = epg?.firstOrNull { it.start <= now && it.end > now }
    val fav = app.store.isFavorite(ch.key).also { app.store.revision }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onFavorite).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 64.dp, height = 40.dp).clip(RoundedCornerShape(6.dp)).background(Card), contentAlignment = Alignment.Center) {
            Text(ch.name.take(3), color = Color.Gray, fontSize = 11.sp)
            AsyncImage(ch.icon, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text((app.catalog.tntOf(ch)?.let { "$it  " } ?: "") + ch.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (cur != null) {
                Text("${hhmm.format(Date(cur.start))}  ${cur.title}", color = Color.LightGray, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                LinearProgressIndicator(progress = { ((now - cur.start).toFloat() / (cur.end - cur.start).coerceAtLeast(1)).coerceIn(0f, 1f) },
                    color = Accent, trackColor = Color(0xFF2A2A33), modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(2.dp))
            }
        }
        if (onFavorite != null) {
            IconButton(onClick = onFavorite) {
                Icon(if (fav) Icons.Default.Star else Icons.Default.StarBorder, "Favori", tint = if (fav) Accent else Color.Gray)
            }
        }
    }
}

// ---------------------------------------------------------------- Télécommande

@Composable
fun RemoteTab() {
    val app = FaouziApp.instance
    val r = app.remote
    val haptic = LocalHapticFeedback.current
    var host by rememberSaveable { mutableStateOf(r.host) }
    var text by rememberSaveable { mutableStateOf("") }
    var touchpad by rememberSaveable { mutableStateOf(false) }
    fun key(code: Int) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); r.key(code) }
    LaunchedEffect(Unit) { if (r.state == FireRemote.State.OFF) r.connect() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // État de la connexion
        val (color, label) = when (r.state) {
            FireRemote.State.ON -> Color(0xFF4CD964) to "Connecté à la Fire TV"
            FireRemote.State.CONNECTING -> Accent to "Connexion…"
            FireRemote.State.WAITING_TV -> Accent to r.message
            FireRemote.State.ERROR -> Color(0xFFFF6B6B) to r.message
            FireRemote.State.OFF -> Color.Gray to "Pas connecté"
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Text(label, color = color, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
            if (r.state == FireRemote.State.ERROR || r.state == FireRemote.State.OFF) TextButton(onClick = { r.connect() }) { Text("Connecter") }
        }

        // Veille / accueil / retour / menu
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.Default.PowerSettingsNew, "Veille") { key(FireRemote.SLEEP) }
            RoundKey(Icons.Default.Home, "Accueil") { key(FireRemote.HOME) }
            RoundKey(Icons.AutoMirrored.Filled.ArrowBack, "Retour") { key(FireRemote.BACK) }
            RoundKey(Icons.Default.Menu, "Menu") { key(FireRemote.MENU) }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pavé tactile", fontSize = 13.sp, color = Color.LightGray)
            Switch(touchpad, { touchpad = it }, modifier = Modifier.padding(start = 8.dp))
        }
        if (touchpad) TouchPad(::key) else DPad(::key)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.Default.FastRewind, "Reculer") { key(FireRemote.REWIND) }
            RoundKey(Icons.Default.PlayArrow, "Lecture / pause") { key(FireRemote.PLAY_PAUSE) }
            RoundKey(Icons.Default.FastForward, "Avancer") { key(FireRemote.FORWARD) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.AutoMirrored.Filled.VolumeDown, "Volume -") { key(FireRemote.VOL_DOWN) }
            RoundKey(Icons.AutoMirrored.Filled.VolumeOff, "Muet") { key(FireRemote.MUTE) }
            RoundKey(Icons.AutoMirrored.Filled.VolumeUp, "Volume +") { key(FireRemote.VOL_UP) }
        }

        // Clavier : texte tapé sur le téléphone, envoyé dans le champ de recherche de la télé
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(text, { text = it }, placeholder = { Text("Écrire sur la télé…") }, singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { r.text(text); text = "" }))
            IconButton(onClick = { r.text(text); text = "" }) { Icon(Icons.AutoMirrored.Filled.Send, "Envoyer", tint = Accent) }
            IconButton(onClick = { key(FireRemote.DEL) }) { Icon(Icons.AutoMirrored.Filled.Backspace, "Effacer") }
        }

        // Applis de la télé
        Text("Ouvrir sur la télé", fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
        val apps = listOf(
            "FaouziTV" to FireRemote.FAOUZITV, "Netflix" to FireRemote.NETFLIX, "YouTube" to FireRemote.YOUTUBE,
            "Disney+" to FireRemote.DISNEY, "Deezer" to FireRemote.DEEZER, "Prime Video" to FireRemote.PRIME,
        )
        apps.chunked(3).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { (name, pkgs) ->
                    OutlinedButton(onClick = { r.launch(*pkgs) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                        Text(name, maxLines = 1, fontSize = 13.sp)
                    }
                }
            }
        }
        OutlinedButton(onClick = { r.openSettings() }, modifier = Modifier.fillMaxWidth()) { Text("Réglages de la Fire TV") }

        // Adresse de la clé
        Text("Adresse de la Fire TV", fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(host, { host = it }, singleLine = true, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            TextButton(onClick = { r.host = host; r.connect() }) { Text("OK") }
        }
        Text(
            "Première fois : sur la Fire TV, va dans Settings › My Fire TV › Developer Options et active « ADB debugging ». " +
                "Quand la télé demande d'autoriser ce téléphone, coche « Always allow from this computer » puis OK. " +
                "L'adresse se trouve dans Settings › My Fire TV › About › Network.",
            color = Color.Gray, fontSize = 12.sp,
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun RoundKey(icon: ImageVector, label: String, size: Int = 56, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Card).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White) }
}

/** Croix directionnelle avec OK au centre. */
@Composable
private fun DPad(key: (Int) -> Unit) {
    Box(Modifier.size(250.dp).clip(CircleShape).background(Color(0xFF16161D)).border(1.dp, Color(0xFF2A2A33), CircleShape)) {
        @Composable
        fun Arrow(icon: ImageVector, label: String, align: Alignment, code: Int) {
            Box(Modifier.align(align).size(80.dp).clip(CircleShape).clickable { key(code) }, contentAlignment = Alignment.Center) {
                Icon(icon, label, tint = Color.White, modifier = Modifier.size(40.dp))
            }
        }
        Arrow(Icons.Default.KeyboardArrowUp, "Haut", Alignment.TopCenter, FireRemote.UP)
        Arrow(Icons.Default.KeyboardArrowDown, "Bas", Alignment.BottomCenter, FireRemote.DOWN)
        Arrow(Icons.Default.KeyboardArrowLeft, "Gauche", Alignment.CenterStart, FireRemote.LEFT)
        Arrow(Icons.Default.KeyboardArrowRight, "Droite", Alignment.CenterEnd, FireRemote.RIGHT)
        Box(Modifier.align(Alignment.Center).size(96.dp).clip(CircleShape).background(Accent).clickable { key(FireRemote.OK) },
            contentAlignment = Alignment.Center) { Text("OK", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 22.sp) }
    }
}

/** Pavé tactile : glisser = flèche, toucher = OK. */
@Composable
private fun TouchPad(key: (Int) -> Unit) {
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF16161D))
            .border(1.dp, Color(0xFF2A2A33), RoundedCornerShape(20.dp))
            .pointerInput(Unit) { detectTapGestures(onTap = { key(FireRemote.OK) }) }
            .pointerInput(Unit) {
                val step = 90f
                detectDragGestures(onDragStart = { dx = 0f; dy = 0f }) { change, drag ->
                    change.consume()
                    dx += drag.x; dy += drag.y
                    // Chaque 90 px de glissé = une flèche (un long glissé fait défiler plusieurs éléments)
                    if (abs(dx) >= step && abs(dx) > abs(dy)) { key(if (dx > 0) FireRemote.RIGHT else FireRemote.LEFT); dx = 0f; dy = 0f }
                    else if (abs(dy) >= step) { key(if (dy > 0) FireRemote.DOWN else FireRemote.UP); dx = 0f; dy = 0f }
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text("Glisse pour bouger · touche pour OK", color = Color.Gray, fontSize = 13.sp) }
}

// ---------------------------------------------------------------- Réglages

@Composable
fun SettingsScreen(nav: Nav) {
    val app = FaouziApp.instance
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf<String?>(null) }
    var updateMsg by remember { mutableStateOf<String?>(null) }
    var dl by remember { mutableStateOf<Float?>(null) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        BackBar(nav, "Réglages")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val c = app.store.credentials
            SectionTitle("Abonnement")
            Text("Serveur : " + (c?.server?.substringAfter("://")?.substringBefore('/')?.substringBefore(':') ?: "—"), color = Color.LightGray)
            if (app.store.expiry > 0) Text("Fin de l'abonnement : " + SimpleDateFormat("d MMMM yyyy", Locale.FRANCE).format(Date(app.store.expiry * 1000)), color = Color.LightGray)
            Button(enabled = refreshing == null, onClick = {
                refreshing = "Mise à jour de la liste…"
                scope.launch {
                    refreshing = try { app.catalog.refresh { refreshing = it }; null } catch (e: Exception) { null.also { updateMsg = "Liste non mise à jour : ${e.message}" } }
                }
            }) { Text(refreshing ?: "Recharger les chaînes, films et séries") }
            OutlinedButton(onClick = {
                app.store.credentials = null
                app.catalog.setCredentials(null)
                nav.reset(Screen.Login)
            }) { Text("Changer d'abonnement") }

            SectionTitle("Mise à jour de l'appli")
            Text("Version 1.0.${com.faouzi.tv.BuildConfig.VERSION_CODE}", color = Color.LightGray)
            val avail = PhoneUpdater.available
            Button(enabled = dl == null, onClick = {
                scope.launch {
                    val info = avail ?: PhoneUpdater.check()
                    if (info == null) { updateMsg = "Tu as déjà la dernière version"; return@launch }
                    try {
                        dl = 0f
                        val f = PhoneUpdater.download(ctx, info) { dl = it }
                        dl = null
                        if (!PhoneUpdater.install(ctx, f)) updateMsg = "Autorise « Installer des applis inconnues » pour FaouziTV Tél, puis réappuie ici"
                    } catch (e: Exception) { dl = null; updateMsg = e.message }
                }
            }) {
                Text(when {
                    dl != null -> "Téléchargement… ${((dl ?: 0f) * 100).toInt()} %"
                    avail != null -> "Installer la version 1.0.${avail.versionCode}"
                    else -> "Vérifier les mises à jour"
                })
            }
            updateMsg?.let { Text(it, color = Accent, fontSize = 13.sp) }

            SectionTitle("Fire TV")
            Text("Adresse : ${app.remote.host} (modifiable dans l'onglet Télécommande)", color = Color.LightGray)
        }
    }
}
