package com.faouzi.tv.ui

import android.view.KeyEvent as AKeyEvent
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.EpgEntry
import com.faouzi.tv.data.LiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Vue vidéo Media3 (sans contrôles : on gère tout au D-pad). */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    player: Player, modifier: Modifier = Modifier, subtitleScale: Float = 1f,
    onSurfaceReady: (() -> Unit)? = null, keepOldImageOnReset: Boolean = true,
    resizeMode: Int = com.faouzi.tv.util.VideoFormat.resizeMode(FaouziApp.instance.store.videoFormat),
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                // Prévenir quand l'écran vidéo est prêt : lancer le flux avant donne le son sans image
                // le temps que le décodeur vidéo retrouve une image complète
                if (onSurfaceReady != null) (videoSurfaceView as? android.view.SurfaceView)?.holder?.let { h ->
                    if (h.surface?.isValid == true) onSurfaceReady()
                    else h.addCallback(object : android.view.SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: android.view.SurfaceHolder) { onSurfaceReady() }
                        override fun surfaceChanged(holder: android.view.SurfaceHolder, f: Int, w: Int, hh: Int) {}
                        override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {}
                    })
                } ?: onSurfaceReady?.invoke()
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                useController = false
                this.resizeMode = resizeMode
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(keepOldImageOnReset)
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                this.player = player
                subtitleView?.apply {
                    setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleScale)
                    setStyle(
                        androidx.media3.ui.CaptionStyleCompat(
                            android.graphics.Color.WHITE, 0x99000000.toInt(), android.graphics.Color.TRANSPARENT,
                            androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null,
                        )
                    )
                }
            }
        },
        update = {
            if (it.player !== player) it.player = player
            if (it.resizeMode != resizeMode) it.resizeMode = resizeMode
        },
        onRelease = { it.player = null },
        modifier = modifier.background(Color.Black),
    )
}

/** Chaînes déjà ouvertes automatiquement dans le lecteur de secours pendant cette session. */
internal object ExternalFallback { val tried = java.util.Collections.synchronizedSet(HashSet<Int>()) }

/** Groupes principaux du Direct (favoris, récentes, toutes, thèmes, enfants), dans l'ordre d'origine. */
fun liveMainGroups(): List<Pair<String, String>> {
    val app = FaouziApp.instance
    return buildList {
        if (app.store.favoriteKeys("live").isNotEmpty()) add("fav" to "★ Favoris")
        if (app.store.recentChannels.isNotEmpty()) add("recent" to "🕘 Récentes")
        add("all" to "Toutes les chaînes")
        // Groupe Enfants juste sous Sport (à la fin des thèmes s'il n'y a pas de Sport)
        val kids = app.catalog.kidsLiveCategories().isNotEmpty()
        val themes = app.catalog.liveThemes()
        val hasSport = themes.any { it.id == "t:sport" }
        themes.forEach {
            add(it.id to it.label)
            if (kids && it.id == "t:sport") add(com.faouzi.tv.data.Catalog.KIDS_GROUP to "🧸 Enfants")
        }
        if (kids && !hasSport) add(com.faouzi.tv.data.Catalog.KIDS_GROUP to "🧸 Enfants")
    }
}

/** Arrête le direct quand l'app passe en arrière-plan, le relance au retour. */
@Composable
fun LiveLifecycle() {
    val owner = LocalLifecycleOwner.current
    val live = FaouziApp.instance.live
    DisposableEffect(owner) {
        var resumeChannel: LiveChannel? = null
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) { resumeChannel = live.current; live.stop() }
            if (e == Lifecycle.Event.ON_START) resumeChannel?.let { live.play(it); resumeChannel = null }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}


/** Chiffre tapé sur la télécommande (rangée de chiffres ou pavé numérique), sinon null. */
private fun digitOf(code: Int): Int? = when (code) {
    in AKeyEvent.KEYCODE_0..AKeyEvent.KEYCODE_9 -> code - AKeyEvent.KEYCODE_0
    in AKeyEvent.KEYCODE_NUMPAD_0..AKeyEvent.KEYCODE_NUMPAD_9 -> code - AKeyEvent.KEYCODE_NUMPAD_0
    else -> null
}

/** TV en direct style TiviMate : groupes | chaînes | aperçu + guide. */
@Composable
fun LiveTab(nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    val live = app.live
    val ver = app.catalog.version
    val rev = app.store.revision
    LiveLifecycle()

    var worldMode by rememberSaveable { mutableStateOf(false) }
    var provMode by rememberSaveable { mutableStateOf(false) }
    val groups = remember(ver, rev, worldMode, provMode) {
        buildList {
            if (worldMode) {
                add("back" to "‹ Chaînes françaises")
                app.catalog.otherLiveCategories().forEach { add(it.id to it.name) }
            } else if (provMode) {
                add("back" to "‹ Chaînes françaises")
                app.catalog.frenchLiveCategories().forEach { add(it.id to it.cleanName) }
            } else {
                // Ordre choisi dans Réglages › « Ordre des catégories »
                addAll(com.faouzi.tv.util.OrderList.apply(liveMainGroups(), app.store.order("live")) { it.first })
                add("guide" to "📅 Grille des programmes ›")
                if (app.catalog.frenchLiveCategories().isNotEmpty()) add("prov" to "📂 Catégories du fournisseur ›")
                if (app.catalog.otherLiveCategories().isNotEmpty()) add("world" to "🌍 Autres pays ›")
            }
        }
    }
    var group by rememberSaveable {
        mutableStateOf(app.store.lastLiveGroup.ifBlank { if (app.store.favoriteKeys("live").isNotEmpty()) "fav" else "all" })
    }
    androidx.activity.compose.BackHandler(enabled = worldMode || provMode) {
        worldMode = false; provMode = false; group = "all"; app.store.lastLiveGroup = "all"; mem.key = "g/all"; mem.restore = true
    }
    // Calculé une fois par groupe (et non à chaque appui sur la télécommande)
    val (inWorld, inProv) = remember(ver, rev, group) {
        app.catalog.otherLiveCategories().any { it.id == group } to app.catalog.frenchLiveCategories().any { it.id == group }
    }
    if (!worldMode && inWorld) worldMode = true
    if (!worldMode && !provMode && inProv) provMode = true
    val nav0 = setOf("world", "prov", "back", "guide")
    if (groups.none { it.first == group && it.first !in nav0 }) group = groups.firstOrNull { it.first !in nav0 }?.first ?: "all"
    // Liste des chaînes : la première tout de suite (retour sur la bonne chaîne), ensuite calculée hors du fil
    // principal et un court instant après l'arrêt sur un groupe : faire défiler les groupes reste fluide.
    val firstKey = remember { Triple(ver, rev, group) }
    var channels by remember { mutableStateOf(app.catalog.channelsOf(group)) }
    LaunchedEffect(ver, rev, group) {
        if (Triple(ver, rev, group) == firstKey) return@LaunchedEffect
        val g = group
        delay(150)
        channels = withContext(Dispatchers.Default) { app.catalog.channelsOf(g) }
    }
    val shownChannels = remember(channels) { channels.distinctBy { it.key } }
    // La chaîne sélectionnée n'est lue que par l'aperçu : la liste ne se redessine pas à chaque appui
    val focusedCh = remember { mutableStateOf<LiveChannel?>(null) }
    val startId = live.current?.id ?: app.store.lastLiveChannel
    val initialKey = channels.firstOrNull { it.id == startId }?.key ?: channels.firstOrNull()?.key
    if (mem.key == null && initialKey != null) { mem.key = "ch/$initialKey"; mem.restore = true }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = channels.indexOfFirst { it.id == startId }.coerceAtLeast(0).let { (it - 3).coerceAtLeast(0) })

    LaunchedEffect(Unit) {
        if (mem.restore) {
            val idx = channels.indexOfFirst { "ch/${it.key}" == mem.key }
            if (idx >= 0) listState.scrollToItem((idx - 3).coerceAtLeast(0))
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (nav.top !is Screen.LiveFull) live.stop() }
    }

    Row(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 12.dp, top = 4.dp)) {
        // Groupes
        LazyColumn(Modifier.width(190.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(groups.distinctBy { it.first }, key = { it.first }) { (id, name) ->
                ListRow(
                    name, selected = id == group,
                    modifier = Modifier.remembered(mem, "g/$id"),
                    onFocus = { if (group != id && id !in nav0) { group = id; app.store.lastLiveGroup = id } },
                    onClick = {
                        when (id) {
                            "world" -> {
                                val first = app.catalog.otherLiveCategories().firstOrNull()
                                if (first != null) { group = first.id; app.store.lastLiveGroup = first.id; mem.key = "g/${first.id}"; mem.restore = true }
                                worldMode = true
                            }
                            "prov" -> {
                                val first = app.catalog.frenchLiveCategories().firstOrNull()
                                if (first != null) { group = first.id; app.store.lastLiveGroup = first.id; mem.key = "g/${first.id}"; mem.restore = true }
                                provMode = true
                            }
                            "guide" -> nav.push(Screen.Guide(group))
                            "back" -> { worldMode = false; provMode = false; group = "all"; app.store.lastLiveGroup = "all"; mem.key = "g/all"; mem.restore = true }
                        }
                    },
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        // Chaînes
        LazyColumn(Modifier.width(310.dp).fillMaxHeight(), state = listState, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (channels.isEmpty()) item { Text(if (group == "fav") "Pas encore de favoris. Appuie sur ≡ (Menu) sur une chaîne pour l'ajouter." else "Aucune chaîne.", color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
            items(shownChannels, key = { it.key }) { ch ->
                val now = app.catalog.cachedEpg(ch.id)?.firstOrNull { it.start <= System.currentTimeMillis() }
                ChannelRow(
                    ch, playing = live.current?.id == ch.id, fav = app.store.isFavorite(ch.key), now = now?.title,
                    num = if (worldMode) ch.num else app.catalog.tntOf(ch) ?: ch.num,
                    modifier = Modifier.remembered(mem, "ch/${ch.key}", initial = ch.key == channels.firstOrNull()?.key)
                        .onLongOk {
                            val added = app.store.toggleFavorite(ch.key)
                            nav.toast = if (added) "★ ${ch.name} ajoutée aux favoris" else "${ch.name} retirée des favoris"
                        }
                        .onKeyEvent { e ->
                            if (isMenuKey(e.nativeKeyEvent.keyCode)) {
                                if (e.type == KeyEventType.KeyUp) {
                                    val added = app.store.toggleFavorite(ch.key)
                                    nav.toast = if (added) "★ ${ch.name} ajoutée aux favoris" else "${ch.name} retirée des favoris"
                                }
                                true
                            } else false
                        },
                    onFocus = { focusedCh.value = ch },
                    onClick = {
                        live.play(ch)
                        nav.push(Screen.LiveFull(group))
                    },
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        // Aperçu + guide
        LivePreview(focusedCh, worldMode, Modifier.weight(1f).fillMaxHeight())
    }
}

/** Aperçu vidéo (avec le son) et guide de la chaîne sélectionnée. Seul ce bloc suit la sélection. */
@Composable
private fun LivePreview(focused: androidx.compose.runtime.State<LiveChannel?>, worldMode: Boolean, modifier: Modifier) {
    val app = FaouziApp.instance
    val live = app.live
    val focusedCh = focused.value
    // Aperçu avec le son, après un court délai sur la chaîne sélectionnée
    LaunchedEffect(focusedCh?.id) {
        val ch = focusedCh ?: return@LaunchedEffect
        delay(if (live.current == null) 0 else 700)
        live.play(ch)
    }
    val previewCh = live.current ?: focusedCh
    var epg by remember { mutableStateOf<List<EpgEntry>>(emptyList()) }
    LaunchedEffect(previewCh?.id) {
        val ch = previewCh ?: return@LaunchedEffect
        epg = app.catalog.cachedEpg(ch.id) ?: emptyList()
        delay(300)
        epg = app.catalog.displayEpg(ch)
    }
        Column(modifier) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
                VideoSurface(live.player, Modifier.fillMaxSize(), keepOldImageOnReset = false)
                if (live.status.isNotEmpty()) Text(live.status, color = C.text, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center).background(Color(0xAA000000)).padding(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            previewCh?.let { ch ->
                Text("${(if (worldMode) ch.num else app.catalog.tntOf(ch) ?: ch.num).let { if (it > 0) "$it  " else "" }}${ch.name}", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            EpgList(epg, Modifier.weight(1f))
            Text("OK : plein écran   OK long ou ≡ : favori   En plein écran : ↑↓ zapper, ← chaîne précédente, → liste, ≡ options", color = C.dim, fontSize = 11.sp)
        }
}

@Composable
private fun EpgList(epg: List<EpgEntry>, modifier: Modifier) {
    val now = System.currentTimeMillis()
    Column(modifier.padding(top = 4.dp)) {
        if (epg.isEmpty()) { Text("Pas de guide TV pour cette chaîne.", color = C.dim, fontSize = 12.sp); return@Column }
        epg.take(5).forEachIndexed { i, e ->
            val current = e.start <= now && e.end > now
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${clock(e.start)}–${clock(e.end)}", color = if (current) C.accent else C.dim, fontSize = 12.sp, modifier = Modifier.width(86.dp))
                Text(e.title, color = if (current) C.text else C.dim, fontSize = 13.sp, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (current) {
                ProgressLine(((now - e.start).toFloat() / (e.end - e.start)).coerceIn(0f, 1f), Modifier.padding(start = 86.dp, end = 20.dp, bottom = 2.dp))
                if (i == 0 && e.description.isNotBlank()) Text(e.description, color = C.dim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 86.dp))
            }
        }
    }
}

@Composable
internal fun ListRow(text: String, selected: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
            .background(if (focused) C.focus else if (selected) C.surface2 else Color.Transparent)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, color = if (focused) Color.Black else if (selected) C.accent else C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ChannelRow(ch: LiveChannel, playing: Boolean, fav: Boolean, now: String?, modifier: Modifier, num: Int = ch.num, onFocus: () -> Unit, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    val fg = if (focused) Color.Black else C.text
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
            .background(if (focused) C.focus else if (playing) C.surface2 else Color.Transparent)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (num > 0) num.toString() else "", color = if (focused) Color.DarkGray else C.dim, fontSize = 12.sp, modifier = Modifier.width(34.dp))
        Box(Modifier.size(44.dp, 28.dp), contentAlignment = Alignment.Center) {
            if (ch.icon != null) AsyncImage(ch.icon, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(ch.name, color = if (playing && !focused) C.accent else fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now != null) Text(now, color = if (focused) Color.DarkGray else C.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (fav) Text("★", color = C.accent, fontSize = 14.sp)
    }
}

/** Plein écran TV : zapping ↑/↓, OK = infos, Menu = options (favori, format de l'image, qualité si la chaîne existe en plusieurs versions). */
@Composable
fun LiveFullScreen(s: Screen.LiveFull, nav: Nav) {
    val app = FaouziApp.instance
    val live = app.live
    LiveLifecycle()
    val channels = remember(app.catalog.version) {
        app.catalog.channelsOf(s.group).ifEmpty { app.catalog.channelsOf("all") }
    }
    var index by remember { mutableIntStateOf(channels.indexOfFirst { it.id == (live.current?.id ?: app.store.lastLiveChannel) }.coerceAtLeast(0)) }
    var showInfo by remember { mutableIntStateOf(1) } // incrémenté pour (ré)afficher le bandeau
    var infoVisible by remember { mutableStateOf(true) }
    // Chaîne hors de la liste (← chaîne précédente venue d'un autre groupe)
    var overrideCh by remember { mutableStateOf<LiveChannel?>(null) }
    var listOpen by remember { mutableStateOf(false) }
    var optsOpen by remember { mutableStateOf(false) }
    // Numéro tapé avec les chiffres de la télécommande (TCL…) : on y va 1,5 s après le dernier chiffre
    var digits by remember { mutableStateOf("") }
    val target = overrideCh ?: channels.getOrNull(index)
    val fr = remember { FocusRequester() }
    androidx.activity.compose.BackHandler(enabled = listOpen || optsOpen) {
        listOpen = false; optsOpen = false; try { fr.requestFocus() } catch (_: Exception) { }
    }

    LaunchedEffect(Unit) {
        if (live.current == null) target?.let { live.play(it) }
        delay(50); try { fr.requestFocus() } catch (_: Exception) { }
    }
    // Zapping : on lance la chaîne quand l'utilisateur arrête d'appuyer
    LaunchedEffect(index) {
        val ch = channels.getOrNull(index) ?: return@LaunchedEffect
        if (live.current?.id != ch.id) { delay(450); live.play(ch) }
    }
    LaunchedEffect(showInfo) { infoVisible = true; delay(5000); infoVisible = false }
    LaunchedEffect(digits) {
        if (digits.isEmpty()) return@LaunchedEffect
        delay(1500)
        val n = digits.toIntOrNull(); digits = ""
        if (n == null) return@LaunchedEffect
        fun numOf(c: LiveChannel) = app.catalog.tntOf(c) ?: c.num
        val i = channels.indexOfFirst { numOf(it) == n }
        if (i >= 0) { overrideCh = null; index = i; showInfo++ }
        else {
            val other = withContext(Dispatchers.Default) { app.catalog.channelsOf("all").firstOrNull { numOf(it) == n } }
            if (other != null) { overrideCh = other; live.play(other); showInfo++ }
            else nav.toast = "Pas de chaîne n° $n"
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val top = nav.top
            val keep = top is Screen.Main && top.tab == Screen.TAB_LIVE
            if (keep && live.inTimeshift) live.goLive()
            if (keep) top.tabFocus[Screen.TAB_LIVE].apply { key = live.current?.let { "ch/${it.key}" }; restore = true }
            else live.stop()
        }
    }
    // Lecteur de secours : l'image reste bloquée malgré toutes les relances → la chaîne s'ouvre dans VLC / MX Player
    // (une seule fois par chaîne : au retour dans FaouziTV, pas de nouvelle ouverture en boucle)
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(live.status) {
        if (live.status != live.recoveryExhausted || !app.store.autoExternalPlayer) return@LaunchedEffect
        val ch = live.streaming ?: live.current ?: return@LaunchedEffect
        if (!ExternalFallback.tried.add(ch.id)) return@LaunchedEffect
        delay(1500)
        if (live.status != live.recoveryExhausted) return@LaunchedEffect
        val url = app.catalog.api?.liveUrl(ch.id, "ts") ?: return@LaunchedEffect
        val name = Apps.playExternally(context, url, ch.name)
        nav.toast = if (name != null) "Image bloquée : ${ch.name} s'ouvre dans $name (Retour pour revenir)"
        else "Image bloquée. Installe VLC (Appstore Amazon) pour un lecteur de secours automatique."
    }
    var epg by remember { mutableStateOf<List<EpgEntry>>(emptyList()) }
    LaunchedEffect(target?.id) {
        val ch = target ?: return@LaunchedEffect
        epg = app.catalog.cachedEpg(ch.id) ?: emptyList()
        epg = app.catalog.displayEpg(ch)
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(fr)
            .onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                if (listOpen || optsOpen) return@onPreviewKeyEvent false // la liste / le menu gèrent leurs touches
                if (e.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent code != AKeyEvent.KEYCODE_BACK && code != AKeyEvent.KEYCODE_HOME
                }
                when (code) {
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_CHANNEL_UP, AKeyEvent.KEYCODE_PAGE_UP -> {
                        overrideCh = null
                        if (channels.isNotEmpty()) index = (index - 1 + channels.size) % channels.size
                        showInfo++; true
                    }
                    AKeyEvent.KEYCODE_DPAD_DOWN, AKeyEvent.KEYCODE_CHANNEL_DOWN, AKeyEvent.KEYCODE_PAGE_DOWN -> {
                        overrideCh = null
                        if (channels.isNotEmpty()) index = (index + 1) % channels.size
                        showInfo++; true
                    }
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER -> {
                        if (infoVisible) infoVisible = false else showInfo++
                        true
                    }
                    // Touches en plus des télécommandes de téléviseur (TCL…) : Info, chiffres
                    AKeyEvent.KEYCODE_INFO -> { if (infoVisible) infoVisible = false else showInfo++; true }
                    in AKeyEvent.KEYCODE_0..AKeyEvent.KEYCODE_9, in AKeyEvent.KEYCODE_NUMPAD_0..AKeyEvent.KEYCODE_NUMPAD_9 -> {
                        if (digits.length < 4) digits += digitOf(code)
                        true
                    }
                    // ← (ou touche « chaîne précédente ») : aller-retour entre deux chaînes
                    AKeyEvent.KEYCODE_DPAD_LEFT, AKeyEvent.KEYCODE_LAST_CHANNEL -> {
                        val prev = live.previous
                        if (prev == null) nav.toast = "Pas encore de chaîne précédente"
                        else {
                            val i = channels.indexOfFirst { it.id == prev.id }
                            if (i >= 0) { overrideCh = null; index = i } else { overrideCh = prev; live.play(prev) }
                            showInfo++
                        }
                        true
                    }
                    // ⏯ : pause du direct (la suite est enregistrée), puis reprise en différé
                    AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AKeyEvent.KEYCODE_MEDIA_PAUSE, AKeyEvent.KEYCODE_MEDIA_PLAY -> {
                        val wantPause = code != AKeyEvent.KEYCODE_MEDIA_PLAY
                        val wantPlay = code != AKeyEvent.KEYCODE_MEDIA_PAUSE
                        if ((live.paused && wantPlay) || (!live.paused && wantPause)) live.togglePause()
                        true
                    }
                    // ⏩ : revenir au direct après une pause
                    AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD, AKeyEvent.KEYCODE_MEDIA_STOP -> {
                        if (live.inTimeshift) { live.goLive(); nav.toast = "Retour au direct" }
                        true
                    }
                    // → : liste des chaînes par-dessus la vidéo
                    AKeyEvent.KEYCODE_DPAD_RIGHT -> { listOpen = true; infoVisible = false; true }
                    AKeyEvent.KEYCODE_MENU, AKeyEvent.KEYCODE_BOOKMARK, KEY_TCL_MENU, AKeyEvent.KEYCODE_PROG_RED -> {
                        // Options : favori, qualité (si plusieurs versions) et format de l'image
                        if (target != null) { optsOpen = true; infoVisible = false }
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        VideoSurface(live.player, Modifier.fillMaxSize(), keepOldImageOnReset = false)
        if (live.status.isNotEmpty()) {
            Text(live.status, color = C.text, fontSize = 15.sp, modifier = Modifier.align(Alignment.TopEnd).padding(24.dp).background(Color(0xAA000000)).padding(10.dp))
        }
        // Pause du direct : « ⏸ Pause » ou « Différé −2:15 »
        if (live.paused || live.inTimeshift) {
            val sec = live.delayMs / 1000
            val late = "%d:%02d".format(sec / 60, sec % 60)
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 28.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(10.dp)).padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (live.paused) "⏸  Pause  ·  −$late" else "Différé  −$late", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(if (live.paused) "⏯ pour reprendre" else "⏯ pause  ·  ⏩ retour au direct", color = C.text.copy(alpha = 0.7f), fontSize = 13.sp)
            }
        }
        if (digits.isNotEmpty()) {
            Text(digits, color = C.text, fontSize = 44.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(32.dp).background(Color(0xAA000000), RoundedCornerShape(8.dp)).padding(horizontal = 18.dp, vertical = 6.dp))
        }
        if (listOpen) {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState(
                initialFirstVisibleItemIndex = (channels.indexOfFirst { it.id == target?.id } - 4).coerceAtLeast(0)
            )
            val currentFr = remember { FocusRequester() }
            // Chaîne en cours hors de la liste (chaîne précédente d'un autre groupe) : focus sur la première
            val focusIdx = channels.indexOfFirst { it.id == target?.id }.coerceAtLeast(0)
            Column(
                Modifier.align(Alignment.CenterStart).width(380.dp).fillMaxHeight()
                    .background(Color(0xEE0B0B0F)).padding(horizontal = 12.dp, vertical = 16.dp).focusTrap()
            ) {
                Text("Chaînes", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(channels, key = { _, c -> c.key }) { i, ch ->
                        val isCur = ch.id == target?.id
                        ChannelRow(
                            ch, playing = isCur, fav = app.store.isFavorite(ch.key),
                            now = app.catalog.cachedEpg(ch.id)?.firstOrNull { it.start <= System.currentTimeMillis() }?.title,
                            modifier = if (i == focusIdx) Modifier.focusRequester(currentFr) else Modifier,
                            onFocus = {},
                            onClick = {
                                overrideCh = null; index = i; listOpen = false; showInfo++
                                try { fr.requestFocus() } catch (_: Exception) { }
                            },
                        )
                    }
                }
            }
            LaunchedEffect(Unit) { delay(80); try { currentFr.requestFocus() } catch (_: Exception) { } }
        }
        if (optsOpen && target != null) {
            val variants = app.catalog.variantsOf(target)
            val playingId = live.streaming?.id ?: target.id
            val firstFr = remember { FocusRequester() }
            fun close() { optsOpen = false; try { fr.requestFocus() } catch (_: Exception) { } }
            Column(
                Modifier.align(Alignment.CenterEnd).width(340.dp).fillMaxHeight()
                    .background(Color(0xEE0B0B0F)).padding(horizontal = 12.dp, vertical = 16.dp).focusTrap(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(target.name, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
                val fav = app.store.isFavorite(target.key)
                ListRow(if (fav) "Retirer des favoris" else "★ Ajouter aux favoris", selected = false, modifier = Modifier.focusRequester(firstFr), onFocus = {}) {
                    val added = app.store.toggleFavorite(target.key)
                    nav.toast = if (added) "★ ${target.name} ajoutée aux favoris" else "${target.name} retirée des favoris"
                    close()
                }
                val extName = remember { Apps.externalPlayer(context)?.second }
                if (extName != null) ListRow("    Ouvrir dans $extName", selected = false, modifier = Modifier, onFocus = {}) {
                    val ch = live.streaming ?: target
                    app.catalog.api?.liveUrl(ch.id, "ts")?.let { Apps.playExternally(context, it, ch.name) }
                    close()
                }
                Text("Format de l'image", color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp))
                com.faouzi.tv.util.VideoFormat.ALL.forEach { f ->
                    val on = app.store.videoFormat == f
                    ListRow((if (on) "▶ " else "    ") + com.faouzi.tv.util.VideoFormat.label(f), selected = on, modifier = Modifier, onFocus = {}) {
                        app.store.videoFormat = f
                        nav.toast = "Image : ${com.faouzi.tv.util.VideoFormat.label(f)}"
                    }
                }
                if (variants.size > 1) Text("Qualité", color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp))
                if (variants.size > 1) variants.forEachIndexed { i, v ->
                    val label = com.faouzi.tv.util.ChannelSort.qualityLabel(v.name) + if (i == 0) " (conseillée)" else ""
                    ListRow((if (v.id == playingId) "▶ " else "    ") + label, selected = v.id == playingId, modifier = Modifier, onFocus = {}) {
                        app.catalog.variantKey(v)?.let { app.store.setLiveVariant(it, v.id) }
                        overrideCh = v
                        live.play(v)
                        showInfo++
                        close()
                    }
                }
                if (variants.size > 1) Text("Si un flux coupe, FaouziTV passe tout seul sur une autre version.", color = C.dim, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp, top = 12.dp))
            }
            LaunchedEffect(Unit) { delay(80); try { firstFr.requestFocus() } catch (_: Exception) { } }
        }
        if (infoVisible && target != null && !listOpen && !optsOpen) {
            val now = System.currentTimeMillis()
            val cur = epg.firstOrNull { it.start <= now && it.end > now }
            val next = epg.firstOrNull { it.start >= (cur?.end ?: now) }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000))))
                    .padding(horizontal = 48.dp, vertical = 24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (target.icon != null) AsyncImage(target.icon, null, contentScale = ContentScale.Fit, modifier = Modifier.size(80.dp, 50.dp))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            "${(app.catalog.tntOf(target) ?: target.num).let { if (it > 0) "$it  " else "" }}${target.name}${if (app.store.isFavorite(target.key)) "  ★" else ""}",
                            color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        )
                        if (cur != null) Text("${clock(cur.start)}–${clock(cur.end)}  ${cur.title}", color = C.text, fontSize = 15.sp, maxLines = 1)
                        if (app.catalog.variantsOf(target).size > 1) Text(
                            "Qualité : ${com.faouzi.tv.util.ChannelSort.qualityLabel((live.streaming ?: target).name)}   ≡ pour changer",
                            color = C.dim, fontSize = 13.sp, maxLines = 1,
                        )
                        if (next != null) Text("Ensuite : ${clock(next.start)}  ${next.title}", color = C.dim, fontSize = 13.sp, maxLines = 1)
                    }
                }
                if (cur != null) ProgressLine(((now - cur.start).toFloat() / (cur.end - cur.start)), Modifier.padding(top = 10.dp))
                // Infos techniques (pour diagnostiquer une image qui se fige)
                Text(live.techInfo(), color = Color(0xFF8A8A94), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

