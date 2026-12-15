package com.faouzi.tv.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Cache binaire compact du catalogue : bien plus rapide à relire que le JSON du fournisseur
 * (ouverture de l'app quasi instantanée sur la Fire TV).
 */
object CatalogCache {
    private const val VERSION = 3
    /** Chaînes : version 4 = avec les jours de replay. */
    private const val LIVE_VERSION = 4

    /** Le cache binaire est valable s'il est plus récent que le JSON d'origine. */
    fun isFresh(bin: File, json: File) = bin.exists() && (!json.exists() || bin.lastModified() >= json.lastModified())

    private fun DataOutputStream.str(s: String?) = writeUTF((s ?: "").let { if (it.length > 600) it.take(600) else it })

    fun writeVod(file: File, items: List<VodItem>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeInt(VERSION); o.writeInt(items.size)
            for (it in items) {
                o.writeInt(it.id); o.str(it.name); o.str(it.image); o.str(it.backdrop); o.str(it.categoryId)
                o.writeDouble(it.rating); o.writeLong(it.added); o.str(it.ext); o.str(it.genre); o.str(it.plot); o.str(it.year)
            }
        }
        tmp.renameTo(file)
    }

    fun readVod(file: File, type: ContentType): List<VodItem>? = readVod(file, type) { it }

    /**
     * Relit le cache en transformant chaque titre au fil de la lecture : le titre brut (avec son résumé)
     * est jeté tout de suite, au lieu de garder 200 000 titres bruts en mémoire en même temps.
     * [map] renvoie null pour ne pas garder le titre (catégorie masquée).
     */
    fun readVod(file: File, type: ContentType, map: (VodItem) -> VodItem?): List<VodItem>? = try {
        DataInputStream(BufferedInputStream(file.inputStream(), 1 shl 16)).use { i ->
            if (i.readInt() != VERSION) return null
            val n = i.readInt()
            val out = ArrayList<VodItem>(n)
            repeat(n) {
                val id = i.readInt(); val name = i.readUTF(); val image = i.readUTF().ifEmpty { null }
                val backdrop = i.readUTF().ifEmpty { null }; val cat = i.readUTF()
                val rating = i.readDouble(); val added = i.readLong(); val ext = i.readUTF()
                val genre = i.readUTF(); val plot = i.readUTF(); val year = i.readUTF()
                map(VodItem(type, id, name, image, backdrop, cat, rating, added, ext, genre, plot, year))?.let { out += it }
            }
            out
        }
    } catch (e: Exception) { null }

    fun writeLive(file: File, items: List<LiveChannel>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeInt(LIVE_VERSION); o.writeInt(items.size)
            for (it in items) {
                o.writeInt(it.id); o.writeInt(it.num); o.str(it.name); o.str(it.icon); o.str(it.categoryId); o.str(it.epgId)
                o.writeInt(it.archiveDays)
            }
        }
        tmp.renameTo(file)
    }

    fun readLive(file: File): List<LiveChannel>? = try {
        DataInputStream(BufferedInputStream(file.inputStream(), 1 shl 16)).use { i ->
            if (i.readInt() != LIVE_VERSION) return null
            val n = i.readInt()
            val out = ArrayList<LiveChannel>(n)
            repeat(n) {
                out += LiveChannel(i.readInt(), i.readInt(), i.readUTF(), i.readUTF().ifEmpty { null }, i.readUTF(), i.readUTF().ifEmpty { null }, i.readInt())
            }
            out
        }
    } catch (e: Exception) { null }

    // ---------- Catalogue déjà préparé (titre propre, genres, langue, nom de recherche) ----------
    // Relu tel quel au démarrage : plus aucun calcul sur les 200 000+ titres, ni lecture des résumés.
    // À augmenter dès que la préparation des titres change (Catalog.enrich)
    private const val PREP_VERSION = 3

    /** Valable s'il est plus récent que le cache brut et calculé avec les mêmes catégories / catégories masquées. */
    fun isPrepFresh(prep: File, bin: File) = prep.exists() && bin.exists() && prep.lastModified() >= bin.lastModified()

    fun writePrepared(file: File, sig: String, items: List<VodItem>, names: List<String>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeInt(PREP_VERSION); o.writeUTF(sig); o.writeInt(items.size)
            items.forEachIndexed { k, it ->
                o.writeInt(it.id); o.str(it.name); o.str(it.image); o.str(it.backdrop); o.str(it.categoryId)
                o.writeDouble(it.rating); o.writeLong(it.added); o.str(it.ext); o.str(it.genre); o.str(it.year)
                o.str(if (it.title == it.name) "" else it.title); o.writeInt(it.yearInt)
                o.writeByte(it.genreIds.size); it.genreIds.forEach { g -> o.str(g) }
                o.writeBoolean(it.latin); o.writeBoolean(it.asian)
                o.str(if (it.norm == it.title) "" else it.norm); o.str(it.lang); o.str(names[k])
            }
        }
        tmp.renameTo(file)
    }

    /**
     * Relit le catalogue préparé, ou null s'il n'est plus bon ([sig] différent, fichier abîmé).
     * [one] ne garde qu'une copie des textes répétés ; les ensembles de genres identiques sont partagés.
     */
    fun readPrepared(file: File, type: ContentType, sig: String, one: (String) -> String): Pair<List<VodItem>, List<String>>? = try {
        DataInputStream(BufferedInputStream(file.inputStream(), 1 shl 16)).use { i ->
            if (i.readInt() != PREP_VERSION || i.readUTF() != sig) return null
            val n = i.readInt()
            val out = ArrayList<VodItem>(n); val names = ArrayList<String>(n)
            val sets = HashMap<String, Set<String>>()
            repeat(n) {
                val id = i.readInt(); val name = i.readUTF(); val image = i.readUTF().ifEmpty { null }
                val backdrop = i.readUTF().ifEmpty { null }; val cat = one(i.readUTF())
                val rating = i.readDouble(); val added = i.readLong(); val ext = one(i.readUTF())
                val genre = one(i.readUTF()); val year = one(i.readUTF())
                val title = i.readUTF().let { t -> if (t.isEmpty()) name else one(t) }; val yearInt = i.readInt()
                val gn = i.readUnsignedByte()
                val g = if (gn == 0) emptySet() else {
                    val l = List(gn) { i.readUTF() }
                    sets.getOrPut(l.joinToString("|")) { l.map(one).toSet() }
                }
                val latin = i.readBoolean(); val asian = i.readBoolean()
                val norm = i.readUTF().let { t -> if (t.isEmpty()) title else one(t) }
                val lang = one(i.readUTF()); names += one(i.readUTF())
                out += VodItem(type, id, name, image, backdrop, cat, rating, added, ext, genre, "", year,
                    title = title, yearInt = yearInt, genreIds = g, latin = latin, norm = norm, lang = lang, asian = asian)
            }
            out to names
        }
    } catch (e: Exception) { null }
}
