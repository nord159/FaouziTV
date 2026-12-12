package com.faouzi.tv.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faouzi.tv.data.AlgeriaMedia
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.HomeScope
import com.faouzi.tv.data.VodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AlgeriaMediaScreen(nav: Nav, mem: FocusMemory, close: () -> Unit) {
    val context = LocalContext.current
    val app = FaouziApp.instance
    val docs by produceState<List<VodItem>?>(null, app.catalog.version, app.catalog.vodReady, app.store.revision) {
        if (app.catalog.vodReady) value = withContext(Dispatchers.Default) {
            app.home.pool(HomeScope.DOCS).filter { AlgeriaMedia.related(it.title, it.plot) }
        }
    }
    fun openExternal(url: String) {
        // Uniquement les fiches publiques ci-dessous, pas de flux intégré, de compte ou de jeton.
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: android.content.ActivityNotFoundException) { nav.toast = "Aucun navigateur ne peut ouvrir ce lien." }
        catch (_: SecurityException) { nav.toast = "Ce lien n’a pas pu être ouvert." }
    }
    BackHandler(onBack = close)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Découvrir l’Algérie", color = C.text, fontWeight = FontWeight.Black, fontSize = 29.sp) }
        item { Text("Voyage, patrimoine, histoire et cuisine · sans clé football", color = C.dim, fontSize = 15.sp) }
        item { TvButton("Retour aux Fennecs", close, Modifier.remembered(mem, "dz-back", initial = true)) }
        item { Text("Documentaires dans ton catalogue", color = C.text, fontWeight = FontWeight.Bold, fontSize = 21.sp) }
        val candidates = docs
        if (candidates.isNullOrEmpty()) item {
            Text(if (candidates == null) "Catalogue en cours de chargement…" else "Aucun documentaire correspondant trouvé parmi les titres accessibles.",
                color = C.dim, fontSize = 14.sp)
        }
        if (candidates != null) items(candidates, key = { "dz-doc/" + it.key }) { title ->
            TvButton(title.title, { openItem(title, nav) }, Modifier.remembered(mem, "dz-doc/" + title.key))
        }
        item { Text("À voir sur YouTube", color = C.text, fontWeight = FontWeight.Bold, fontSize = 21.sp) }
        items(AlgeriaMedia.youtube, key = { it.youtubeId }) { pick ->
            TvButton(pick.title + " · " + pick.detail, { Apps.openYouTubeVideo(context, pick.youtubeId, nav) },
                Modifier.remembered(mem, "dz-yt/" + pick.youtubeId))
        }
        item { Text("Fictions inspirées de l’Algérie", color = C.text, fontWeight = FontWeight.Bold, fontSize = 21.sp) }
        item { Text("Les liens ouvrent les fiches des plateformes. Accès selon ton compte et leur catalogue.", color = C.dim, fontSize = 14.sp) }
        item { TvButton("Netflix · Opération Torch", { openExternal("https://www.netflix.com/fr/title/81409112") }, Modifier.remembered(mem, "dz-torch")) }
        item { TvButton("Netflix · L’Adieu", { openExternal("https://www.netflix.com/fr/title/82792213") }, Modifier.remembered(mem, "dz-adieu")) }
        item { TvButton("ARTE · El’Sardines (VOSTFR)", { openExternal("https://www.arte.tv/fr/videos/117692-001-A/el-sardines-1-6/") }, Modifier.remembered(mem, "dz-sardines")) }
    }
}
