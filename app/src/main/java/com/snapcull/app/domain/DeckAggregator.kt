package com.snapcull.app.domain

import android.content.res.Resources
import android.util.Base64
import com.snapcull.app.R
import com.snapcull.app.data.DuplicateMode
import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.SettingsRepository
import com.snapcull.app.data.db.MediaBlurEntity
import com.snapcull.app.data.db.MediaDao
import com.snapcull.app.data.db.MediaFaceEntity
import com.snapcull.app.data.db.MediaHashEntity
import com.snapcull.app.data.db.MediaTypeEntity
import com.snapcull.app.data.model.Deck
import com.snapcull.app.data.model.DeckType
import com.snapcull.app.data.model.DuplicateGroup
import com.snapcull.app.data.model.MediaItem
import com.snapcull.app.data.model.MediaStatus
import com.snapcull.app.data.model.ROOT_FOLDER_KEY
import com.snapcull.app.data.model.YearMonths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

const val DECK_DATE = "date"
const val DECK_TYPE = "type"
const val DECK_FOLDERS = "folders"
private const val FOLDER_ID_PREFIX = "folder_"

/** Ventana temporal para considerar dos fotos como posible ráfaga (modo similares). */
private const val SIMILAR_WINDOW_MS = 10 * 60 * 1000L
/** Máxima distancia de Hamming (de 64 bits) para considerar dos dHash similares. */
private const val SIMILAR_MAX_DISTANCE = 10

private val CATEGORY_IDS = mapOf(
    DeckType.GIF to "type_gif",
    DeckType.STICKERS to "type_stickers",
    DeckType.SCREENSHOTS to "type_screenshots",
    DeckType.MEMES to "type_memes",
    DeckType.DOWNLOADS to "type_downloads",
    DeckType.BLURRY to "type_blurry",
    DeckType.PORTRAITS to "type_portraits",
    DeckType.GROUPS to "type_groups",
)

/**
 * Compone los mazos de revisión a partir de la lista completa de MediaStore.
 * Usa la fecha efectiva de cada ítem (DATE_TAKEN o DATE_ADDED como respaldo).
 *
 * La detección de duplicados NO se ejecuta al cargar los mazos: se hace bajo
 * demanda (ver [scanDuplicates]) y se cachea en la tabla `media_hash`.
 */
class DeckAggregator(
    private val repo: MediaStoreRepository,
    private val dao: MediaDao,
    private val settings: SettingsRepository,
    private val resourcesProvider: () -> Resources,
    private val faceDetector: FaceDetector,
) {
    private val detector = DuplicateDetector(repo)
    private val typeClassifier = TypeClassifier(repo)
    private val blurDetector = BlurDetector(repo)

    private fun res(): Resources = resourcesProvider()
    private fun elems(n: Int): String = res().getQuantityString(R.plurals.elements_count, n, n)
    private fun photoCount(n: Int): String = res().getQuantityString(R.plurals.photos_count, n, n)
    private fun videoCount(n: Int): String = res().getQuantityString(R.plurals.videos_count, n, n)
    private fun monthCount(n: Int): String = res().getQuantityString(R.plurals.months_count, n, n)
    private fun folderCount(n: Int): String = res().getQuantityString(R.plurals.folders_count, n, n)
    private fun categoryCount(n: Int): String = res().getQuantityString(R.plurals.categories_count, n, n)
    private fun memoryCount(n: Int): String = res().getQuantityString(R.plurals.memories_count, n, n)

    suspend fun getDecks(): List<Deck> = withContext(Dispatchers.IO) {
        val all = visibleItems()
        val states = dao.all().associate { it.mediaId to it.status }
        val decided = states.filterValues { it != MediaStatus.PENDING.name }.keys
        val now = Calendar.getInstance()
        val decks = mutableListOf<Deck>()
        val r = res()

        fun reviewed(items: List<MediaItem>): Int = items.count { it.id in decided }

        // Todos: garantiza que ninguna foto/vídeo indexado sea inalcanzable
        if (all.isNotEmpty()) {
            decks.add(
                Deck(
                    "all", r.getString(R.string.all), elems(all.size),
                    DeckType.ALL, all.size, all.sumOf { it.sizeBytes },
                    reviewed = reviewed(all),
                )
            )
        }

        // Conservadas: lo que dio like, para revisarlo o restaurarlo a pendientes
        val kept = all.filter { states[it.id] == MediaStatus.KEEP.name }
        if (kept.isNotEmpty()) {
            decks.add(
                Deck(
                    "kept", r.getString(R.string.deck_kept), elems(kept.size),
                    DeckType.KEPT, kept.size, kept.sumOf { it.sizeBytes },
                    reviewed = kept.size,
                )
            )
        }

        // "Por fecha": agrupa el desglose de todos los meses (ver [monthGroups])
        val monthDecks = buildMonthDecks(all, decided)
        if (monthDecks.isNotEmpty()) {
            val years = monthDecks.map { parseMonthId(it.id).first }.distinct()
            val range = if (years.size > 1) r.getString(R.string.date_range, years.min(), years.max()) else ""
            decks.add(
                Deck(
                    DECK_DATE, r.getString(R.string.deck_date),
                    monthCount(monthDecks.size) + range,
                    DeckType.DATE,
                    monthDecks.sumOf { it.count },
                    monthDecks.sumOf { it.totalBytes },
                    reviewed = monthDecks.sumOf { it.reviewed },
                )
            )
        }

        // "Por carpeta": desglose por carpeta (ver [folderDecks])
        val folderDecks = buildFolderDecks(all, decided)
        if (folderDecks.isNotEmpty()) {
            decks.add(
                Deck(
                    DECK_FOLDERS, r.getString(R.string.deck_folders),
                    folderCount(folderDecks.size),
                    DeckType.FOLDERS,
                    folderDecks.sumOf { it.count },
                    folderDecks.sumOf { it.totalBytes },
                    reviewed = folderDecks.sumOf { it.reviewed },
                )
            )
        }

        // WhatsApp (por ruta)
        val wa = all.filter { isWhatsApp(it) }
        if (wa.isNotEmpty()) {
            decks.add(
                Deck("whatsapp", "WhatsApp", elems(wa.size),
                    DeckType.WHATSAPP, wa.size, wa.sumOf { it.sizeBytes },
                    reviewed = reviewed(wa))
            )
        }

        // "Por tipo": agrupa las categorías (ver [typeDecks]) usando la lista ya cargada
        val typeDecks = typeDecksInternal(all, decided)
        if (typeDecks.isNotEmpty()) {
            decks.add(
                Deck(
                    DECK_TYPE, r.getString(R.string.deck_type),
                    categoryCount(typeDecks.size),
                    DeckType.TYPE,
                    typeDecks.sumOf { it.count },
                    typeDecks.sumOf { it.totalBytes },
                    reviewed = typeDecks.sumOf { it.reviewed },
                )
            )
        }

        // Vídeos pesados (por tamaño descendente)
        val videos = all.filter { it.isVideo }.sortedByDescending { it.sizeBytes }
        if (videos.isNotEmpty()) {
            decks.add(
                Deck("videos_heavy", r.getString(R.string.deck_heavy_videos), videoCount(videos.size),
                    DeckType.HEAVY_VIDEOS, videos.size, videos.sumOf { it.sizeBytes },
                    reviewed = reviewed(videos))
            )
        }

        // En este día (mismo día/mes de años anteriores)
        val day = all.filter {
            it.dateTaken > 0 &&
                sameMonthDay(it.dateTaken, now) &&
                toYear(it.dateTaken) != now.get(Calendar.YEAR)
        }
        if (day.isNotEmpty()) {
            decks.add(
                Deck("on_this_day", r.getString(R.string.deck_on_this_day), memoryCount(day.size),
                    DeckType.ON_THIS_DAY, day.size, day.sumOf { it.sizeBytes },
                    reviewed = reviewed(day))
            )
        }

        // Duplicados: siempre visible, pero SIN escanear en la carga inicial.
        val analysisAll = analysisItems(all)
        val hashes = dao.allHashes().associateBy { it.mediaId }
        val analyzed = isAnalyzed(analysisAll, hashes)
        val dupGroups = if (analyzed) {
            groupsFor(analysisAll, hashes, settings.duplicateMode.value)
        } else {
            emptyList()
        }
        val groupCount = dupGroups.size
        val totalInGroups = dupGroups.sumOf { 1 + it.duplicateCount }
        val subtitle = when {
            !analyzed -> r.getString(R.string.deck_dup_search)
            groupCount > 0 -> r.getString(R.string.deck_dup_summary, totalInGroups, groupCount)
            else -> r.getString(R.string.deck_dup_none)
        }
        val allGroupMembers = dupGroups.flatMap { g -> listOf(g.original) + g.duplicates }
        decks.add(
            Deck(
                "duplicates", r.getString(R.string.deck_duplicates), subtitle,
                DeckType.DUPLICATES, totalInGroups,
                allGroupMembers.sumOf { it.sizeBytes },
                reviewed = allGroupMembers.count { it.id in decided },
            )
        )

        decks
    }

    suspend fun itemsFor(deck: Deck): List<MediaItem> = withContext(Dispatchers.IO) {
        val all = visibleItems()
        when (deck.type) {
            DeckType.ALL -> all
            DeckType.DATE, DeckType.TYPE, DeckType.FOLDERS -> emptyList()
            DeckType.FOLDER -> {
                val path = decodeFolderId(deck.id) ?: return@withContext emptyList()
                all.filter { folderKey(it) == path }
            }
            DeckType.KEPT -> {
                val keptIds = dao.byStatus(MediaStatus.KEEP.name).map { it.mediaId }.toSet()
                all.filter { it.id in keptIds }
            }
            DeckType.MONTH -> {
                val (y, m) = parseMonthId(deck.id)
                all.filter { it.dateTaken > 0 && sameMonth(it.dateTaken, y, m) }
            }
            DeckType.GIF, DeckType.STICKERS, DeckType.SCREENSHOTS,
            DeckType.MEMES, DeckType.DOWNLOADS -> {
                val bit = typeClassifier.flagFor(deck.type) ?: 0
                val cache = dao.allTypes().associateBy { it.mediaId }
                all.filter { item ->
                    val c = cache[item.id]
                    c != null && c.sizeBytes == item.sizeBytes && c.dateTaken == item.dateTaken &&
                        (c.flags and bit) != 0
                }
            }
            DeckType.BLURRY -> {
                val analysisAll = analysisItems(all)
                val blurMap = dao.allBlur().associateBy { it.mediaId }
                if (isBlurAnalyzed(analysisAll, blurMap)) {
                    blurryItemsFrom(analysisAll, blurMap, settings.blurSensitivity.value.threshold)
                } else {
                    emptyList()
                }
            }
            DeckType.PORTRAITS, DeckType.GROUPS -> {
                val analysisAll = analysisItems(all)
                val faceMap = dao.allFaces().associateBy { it.mediaId }
                if (isFaceAnalyzed(analysisAll, faceMap)) {
                    faceItemsFrom(analysisAll, faceMap, deck.type == DeckType.GROUPS)
                } else {
                    emptyList()
                }
            }
            DeckType.WHATSAPP ->
                all.filter { isWhatsApp(it) }
            DeckType.HEAVY_VIDEOS ->
                all.filter { it.isVideo }.sortedByDescending { it.sizeBytes }
            DeckType.ON_THIS_DAY -> {
                val now = Calendar.getInstance()
                all.filter {
                    it.dateTaken > 0 &&
                        sameMonthDay(it.dateTaken, now) &&
                        toYear(it.dateTaken) != now.get(Calendar.YEAR)
                }
            }
            DeckType.DUPLICATES -> emptyList()
        }
    }

    /** Desglose de "Por fecha": meses con contenido agrupados por año (descendente). */
    suspend fun monthGroups(): List<YearMonths> = withContext(Dispatchers.IO) {
        val decks = buildMonthDecks(visibleItems(), decidedIds())
        decks
            .groupBy { parseMonthId(it.id).first }
            .toSortedMap(compareByDescending { it })
            .map { (year, list) -> YearMonths(year, list) }
    }

    /** Categorías de "Por tipo" (solo las que tienen contenido), en orden fijo. */
    suspend fun typeDecks(): List<Deck> = withContext(Dispatchers.IO) {
        val all = visibleItems()
        typeDecksInternal(all, decidedIds())
    }

    private suspend fun typeDecksInternal(
        all: List<MediaItem>,
        decided: Set<Long>,
    ): List<Deck> {
        val typeCache = runCatching { dao.allTypes() }.getOrDefault(emptyList())
            .associateBy { it.mediaId }
        val order = listOf(
            DeckType.GIF, DeckType.STICKERS, DeckType.SCREENSHOTS,
            DeckType.MEMES, DeckType.DOWNLOADS,
            DeckType.PORTRAITS, DeckType.GROUPS,
        )
        val r = res()
        val decks = order.mapNotNull { type ->
            val bit = typeClassifier.flagFor(type)
            val items = if (bit != null) {
                all.filter { (typeClassifier.effectiveFlags(it, typeCache) and bit) != 0 }
            } else {
                null // Portraits/Groups se añaden abajo
            } ?: return@mapNotNull null
            if (items.isEmpty()) return@mapNotNull null
            Deck(
                CATEGORY_IDS.getValue(type), categoryTitle(type),
                elems(items.size), type, items.size, items.sumOf { it.sizeBytes },
                reviewed = items.count { it.id in decided },
            )
        }.toMutableList()

        // Retratos y Fotos en grupo: escaneo de caras bajo demanda
        val faceAll = analysisItems(all)
        val faceMap = dao.allFaces().associateBy { it.mediaId }
        if (isFaceAnalyzed(faceAll, faceMap)) {
            for (ft in listOf(DeckType.PORTRAITS, DeckType.GROUPS)) {
                val list = faceItemsFrom(faceAll, faceMap, ft == DeckType.GROUPS)
                decks.add(
                    Deck(
                        CATEGORY_IDS.getValue(ft), categoryTitle(ft),
                        elems(list.size), ft, list.size, list.sumOf { it.sizeBytes },
                        reviewed = list.count { it.id in decided },
                    )
                )
            }
        } else {
            for (ft in listOf(DeckType.PORTRAITS, DeckType.GROUPS)) {
                decks.add(
                    Deck(
                        CATEGORY_IDS.getValue(ft), categoryTitle(ft),
                        r.getString(R.string.deck_analyze), ft, 0, 0L,
                    )
                )
            }
        }

        // Posiblemente borrosas: escaneo bajo demanda (como duplicados)
        val analysisAll = analysisItems(all)
        val blurMap = dao.allBlur().associateBy { it.mediaId }
        if (isBlurAnalyzed(analysisAll, blurMap)) {
            val blurry = blurryItemsFrom(analysisAll, blurMap, settings.blurSensitivity.value.threshold)
            decks.add(
                Deck(
                    CATEGORY_IDS.getValue(DeckType.BLURRY), categoryTitle(DeckType.BLURRY),
                    if (blurry.isEmpty()) r.getString(R.string.deck_blurry_none) else elems(blurry.size),
                    DeckType.BLURRY, blurry.size, blurry.sumOf { it.sizeBytes },
                    reviewed = blurry.count { it.id in decided },
                )
            )
        } else {
            decks.add(
                Deck(
                    CATEGORY_IDS.getValue(DeckType.BLURRY), categoryTitle(DeckType.BLURRY),
                    r.getString(R.string.deck_analyze), DeckType.BLURRY, 0, 0L,
                )
            )
        }
        return decks
    }

    // --------------------------------------------------------------- tipos

    suspend fun hasAnalyzedTypes(): Boolean = withContext(Dispatchers.IO) {
        val all = visibleItems()
        val map = runCatching { dao.allTypes() }.getOrDefault(emptyList()).associateBy { it.mediaId }
        all.all { item ->
            val c = map[item.id]
            c != null && c.sizeBytes == item.sizeBytes && c.dateTaken == item.dateTaken
        }
    }

    suspend fun scanTypes(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            val all = visibleItems()
            val cached = runCatching { dao.allTypes() }.getOrDefault(emptyList()).associateBy { it.mediaId }
            val toCompute = all.filter { item ->
                val c = cached[item.id]
                c == null || c.sizeBytes != item.sizeBytes || c.dateTaken != item.dateTaken
            }
            val total = all.size
            var done = total - toCompute.size
            onProgress(done, total)
            if (toCompute.isEmpty()) return@withContext
            val batch = ArrayList<MediaTypeEntity>(256)
            for (item in toCompute) {
                val flags = typeClassifier.computeFlags(item)
                batch.add(MediaTypeEntity(item.id, item.sizeBytes, item.dateTaken, flags))
                if (batch.size >= 256) {
                    dao.upsertTypes(batch.toList())
                    batch.clear()
                }
                done++
                onProgress(done, total)
                yield()
            }
            if (batch.isNotEmpty()) dao.upsertTypes(batch.toList())
        }

    /** Huella barata para validar la caché del catálogo de mazos. */
    suspend fun catalogFingerprint(): String = withContext(Dispatchers.IO) {
        val media = runCatching { repo.mediaFingerprint() }.getOrNull() ?: return@withContext ""
        val states = runCatching { "${dao.countStates()}:${dao.maxStateUpdatedAt()}" }.getOrDefault("0:0")
        val h = runCatching { dao.countHashes() }.getOrDefault(0)
        val b = runCatching { dao.countBlur() }.getOrDefault(0)
        val f = runCatching { dao.countFaces() }.getOrDefault(0)
        val t = runCatching { dao.countTypes() }.getOrDefault(0)
        val ex = settings.excludedFolders.value.sorted().joinToString(",")
        val flags = "${settings.excludeFoldersFromDecks.value}:${settings.duplicateMode.value.name}:${settings.appLanguage.value.tag}"
        "$media|$states|$h|$b|$f|$t|$ex|$flags"
    }

    // --------------------------------------------------------------- borrosas

    suspend fun hasAnalyzedBlurry(): Boolean = withContext(Dispatchers.IO) {
        val all = analysisItems(visibleItems())
        isBlurAnalyzed(all, dao.allBlur().associateBy { it.mediaId })
    }

    suspend fun scanBlurry(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            val all = analysisItems(visibleItems())
            val cached = dao.allBlur().associateBy { it.mediaId }
            val newScores = blurDetector.computeScores(all, cached, onProgress, onBatch = { dao.upsertBlur(it) })
            if (newScores.isNotEmpty()) dao.upsertBlur(newScores)
        }

    private fun isBlurAnalyzed(items: List<MediaItem>, map: Map<Long, MediaBlurEntity>): Boolean {
        val images = items.filter { !it.isVideo }
        if (images.isEmpty()) return true
        return images.all { img ->
            val b = map[img.id]
            b != null && b.sizeBytes == img.sizeBytes && b.dateTaken == img.dateTaken
        }
    }

    // --------------------------------------------------------------- caras

    suspend fun hasAnalyzedFaces(): Boolean = withContext(Dispatchers.IO) {
        val all = analysisItems(visibleItems())
        isFaceAnalyzed(all, dao.allFaces().associateBy { it.mediaId })
    }

    suspend fun scanFaces(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            val all = analysisItems(visibleItems())
            val cached = dao.allFaces().associateBy { it.mediaId }
            val newFaces = faceDetector.computeFaces(all, cached, onProgress, onBatch = { dao.upsertFaces(it) })
            if (newFaces.isNotEmpty()) dao.upsertFaces(newFaces)
        }

    private fun isFaceAnalyzed(items: List<MediaItem>, map: Map<Long, MediaFaceEntity>): Boolean {
        val images = items.filter { !it.isVideo }
        if (images.isEmpty()) return true
        return images.all { img ->
            val f = map[img.id]
            f != null && f.sizeBytes == img.sizeBytes && f.dateTaken == img.dateTaken
        }
    }

    private fun faceItemsFrom(
        items: List<MediaItem>,
        map: Map<Long, MediaFaceEntity>,
        groups: Boolean,
    ): List<MediaItem> =
        items.filter { img ->
            if (img.isVideo) return@filter false
            val f = map[img.id] ?: return@filter false
            if (f.sizeBytes != img.sizeBytes || f.dateTaken != img.dateTaken) return@filter false
            if (groups) f.faceCount >= 2 else f.faceCount == 1
        }

    private fun blurryItemsFrom(
        items: List<MediaItem>,
        map: Map<Long, MediaBlurEntity>,
        threshold: Float,
    ): List<MediaItem> =
        items.filter { img ->
            if (img.isVideo) return@filter false
            val b = map[img.id] ?: return@filter false
            if (b.sizeBytes != img.sizeBytes || b.dateTaken != img.dateTaken) return@filter false
            b.score >= 0f && b.score < threshold
        }.sortedBy { map[it.id]?.score ?: Float.MAX_VALUE }

    /** Resuelve cualquier mazo por id, incluidos los mensuales y los de categoría. */
    suspend fun deckById(id: String): Deck? = withContext(Dispatchers.IO) {
        if (id.startsWith("month_")) {
            val all = visibleItems()
            val (y, m) = parseMonthId(id)
            val items = all.filter { it.dateTaken > 0 && sameMonth(it.dateTaken, y, m) }
            if (items.isEmpty()) null
            else Deck(
                id, monthTitle(m, y), elems(items.size),
                DeckType.MONTH, items.size, items.sumOf { it.sizeBytes },
            )
        } else if (id.startsWith("type_")) {
            typeDecks().firstOrNull { it.id == id }
        } else if (id.startsWith(FOLDER_ID_PREFIX)) {
            folderDecks().firstOrNull { it.id == id }
        } else {
            getDecks().firstOrNull { it.id == id }
        }
    }

    /** Desglose de "Por carpeta": una entrada por carpeta (ordenadas por tamaño). */
    suspend fun folderDecks(): List<Deck> = withContext(Dispatchers.IO) {
        buildFolderDecks(visibleItems(), decidedIds())
    }

    private fun folderKey(item: MediaItem): String =
        item.relativePath.trimEnd('/').ifBlank { ROOT_FOLDER_KEY }

    private fun folderId(path: String): String {
        val encoded = Base64.encodeToString(
            path.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        return FOLDER_ID_PREFIX + encoded
    }

    private fun decodeFolderId(id: String): String? {
        if (!id.startsWith(FOLDER_ID_PREFIX)) return null
        return runCatching {
            val bytes = Base64.decode(
                id.removePrefix(FOLDER_ID_PREFIX),
                Base64.URL_SAFE or Base64.NO_PADDING,
            )
            String(bytes, Charsets.UTF_8)
        }.getOrNull()
    }

    private fun buildFolderDecks(all: List<MediaItem>, decided: Set<Long>): List<Deck> {
        val r = res()
        return all.groupBy { folderKey(it) }
            .map { (path, items) ->
                Deck(
                    folderId(path),
                    if (path == ROOT_FOLDER_KEY) r.getString(R.string.root_folder) else path,
                    elems(items.size),
                    DeckType.FOLDER, items.size, items.sumOf { it.sizeBytes },
                    reviewed = items.count { it.id in decided },
                )
            }
            .sortedByDescending { it.totalBytes }
    }

    private fun categoryTitle(type: DeckType): String = when (type) {
        DeckType.GIF -> res().getString(R.string.cat_gif)
        DeckType.STICKERS -> res().getString(R.string.cat_stickers)
        DeckType.SCREENSHOTS -> res().getString(R.string.cat_screenshots)
        DeckType.MEMES -> res().getString(R.string.cat_memes)
        DeckType.DOWNLOADS -> res().getString(R.string.cat_downloads)
        DeckType.BLURRY -> res().getString(R.string.cat_blurry)
        DeckType.PORTRAITS -> res().getString(R.string.cat_portraits)
        DeckType.GROUPS -> res().getString(R.string.cat_groups)
        else -> ""
    }

    private suspend fun decidedIds(): Set<Long> =
        dao.all()
            .filter { it.status != MediaStatus.PENDING.name }
            .map { it.mediaId }
            .toSet()

    private fun buildMonthDecks(
        all: List<MediaItem>,
        decided: Set<Long> = emptySet(),
    ): List<Deck> {
        val byMonth = all
            .filter { it.dateTaken > 0 }
            .groupBy { monthKey(it.dateTaken) }
            .toSortedMap(compareByDescending { it })
        return byMonth.map { (key, items) ->
            val (y, m) = parseMonthKey(key)
            val id = "month_${y}_${String.format(Locale.US, "%02d", m + 1)}"
            Deck(id, monthTitle(m, y), elems(items.size),
                DeckType.MONTH, items.size, items.sumOf { it.sizeBytes },
                reviewed = items.count { it.id in decided })
        }
    }

    // ------------------------------------------------------------ duplicados

    /**
     * Elimina de Room las entradas de medios que ya no existen en MediaStore
     * (fotos borradas fuera de la app). Así los contadores y los análisis no se
     * quedan con datos huérfanos.
     */
    suspend fun pruneOrphans() = withContext(Dispatchers.IO) {
        val valid = repo.allItems().map { it.id }.toSet()
        val orphanStates = dao.all().map { it.mediaId }.filter { it !in valid }
        val orphanHashes = dao.allHashes().map { it.mediaId }.filter { it !in valid }
        val orphanBlur = dao.allBlur().map { it.mediaId }.filter { it !in valid }
        val orphanGeo = dao.allGeo().map { it.mediaId }.filter { it !in valid }
        val orphanFaces = dao.allFaces().map { it.mediaId }.filter { it !in valid }
        val orphanTypes = dao.allTypes().map { it.mediaId }.filter { it !in valid }
        orphanStates.chunked(500).forEach { dao.deleteStates(it) }
        orphanHashes.chunked(500).forEach { dao.deleteHashes(it) }
        orphanBlur.chunked(500).forEach { dao.deleteBlur(it) }
        orphanGeo.chunked(500).forEach { dao.deleteGeo(it) }
        orphanFaces.chunked(500).forEach { dao.deleteFaces(it) }
        orphanTypes.chunked(500).forEach { dao.deleteTypes(it) }
    }

    /**
     * Ítems visibles para mazos y revisión. Si está activo el ajuste
     * "excluir también de mazos y revisión", se quitan las carpetas excluidas.
     */
    private suspend fun visibleItems(): List<MediaItem> {
        val all = repo.allItems()
        return if (settings.excludeFoldersFromDecks.value) {
            all.filter { !settings.isExcluded(it.relativePath) }
        } else {
            all
        }
    }

    /** Ítems que participan en los análisis (duplicados y borrosas), sin carpetas excluidas. */
    private fun analysisItems(all: List<MediaItem>): List<MediaItem> =
        all.filter { !settings.isExcluded(it.relativePath) }

    /** ¿Se ha analizado ya la galería? (todos los hashes de imagen al día) */
    suspend fun hasAnalyzedDuplicates(): Boolean = withContext(Dispatchers.IO) {
        val all = analysisItems(visibleItems())
        isAnalyzed(all, dao.allHashes().associateBy { it.mediaId })
    }

    /** Grupos de duplicados a partir de los hashes ya guardados (rápido, sin decodificar). */
    suspend fun duplicateGroups(
        mode: DuplicateMode = settings.duplicateMode.value,
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val all = analysisItems(visibleItems())
        groupsFor(all, dao.allHashes().associateBy { it.mediaId }, mode)
    }

    /**
     * Escanea duplicados: calcula los hashes que falten o estén desactualizados,
     * los persiste y devuelve los grupos resultantes (en modo exacto).
     */
    suspend fun scanDuplicates(
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val all = analysisItems(visibleItems())
        val cached = dao.allHashes().associateBy { it.mediaId }
        val newHashes = detector.computeHashes(all, cached, onProgress, onBatch = { dao.upsertHashes(it) })
        if (newHashes.isNotEmpty()) dao.upsertHashes(newHashes)
        exactGroupsFrom(all, dao.allHashes().associateBy { it.mediaId })
    }

    private fun isAnalyzed(items: List<MediaItem>, hashes: Map<Long, MediaHashEntity>): Boolean {
        val images = items.filter { !it.isVideo }
        if (images.isEmpty()) return true
        return images.all { img ->
            val h = hashes[img.id]
            h != null && h.sizeBytes == img.sizeBytes && h.dateTaken == img.dateTaken
        }
    }

    private fun groupsFor(
        items: List<MediaItem>,
        hashes: Map<Long, MediaHashEntity>,
        mode: DuplicateMode,
    ): List<DuplicateGroup> = when (mode) {
        DuplicateMode.EXACT -> exactGroupsFrom(items, hashes)
        DuplicateMode.SIMILAR -> similarGroupsFrom(items, hashes)
    }

    /** Imágenes con hash válido y actualizado. */
    private fun validHashedImages(
        items: List<MediaItem>,
        hashes: Map<Long, MediaHashEntity>,
    ): List<Pair<MediaItem, MediaHashEntity>> =
        items.filter { !it.isVideo }.mapNotNull { item ->
            val h = hashes[item.id] ?: return@mapNotNull null
            if (h.colorBits < 0) return@mapNotNull null // no se pudo hashear
            if (h.sizeBytes != item.sizeBytes || h.dateTaken != item.dateTaken) return@mapNotNull null
            item to h
        }

    /**
     * Modo EXACTO: fotos visualmente idénticas (mismo dHash y color medio).
     * Original = la más antigua.
     */
    private fun exactGroupsFrom(
        items: List<MediaItem>,
        hashes: Map<Long, MediaHashEntity>,
    ): List<DuplicateGroup> =
        validHashedImages(items, hashes)
            .groupBy({ it.second.hash to it.second.colorBits }, { it.first })
            .values
            .filter { it.size > 1 }
            .map { list ->
                val sorted = list.sortedBy { it.dateTaken }
                DuplicateGroup(original = sorted.first(), duplicates = sorted.drop(1))
            }
            .sortedByDescending { it.duplicateCount }

    /**
     * Modo SIMILARES: agrupa ráfagas / fotos casi iguales.
     * - Unión primero de coincidencias exactas (aunque sean lejanas en el tiempo).
     * - Pares dentro de una ventana de ±10 min con Hamming ≤ 10 bits y color próximo.
     * - Original = la de mayor resolución (empate: la más antigua).
     */
    private fun similarGroupsFrom(
        items: List<MediaItem>,
        hashes: Map<Long, MediaHashEntity>,
    ): List<DuplicateGroup> {
        val pairs = validHashedImages(items, hashes)
        val n = pairs.size
        if (n < 2) return emptyList()

        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != c) {
                val p = parent[c]
                parent[c] = r
                c = p
            }
            return r
        }
        fun union(a: Int, b: Int) {
            val ra = find(a); val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        // 1) coincidencias exactas (independientes de la fecha)
        val exactMap = HashMap<Pair<Long, Int>, Int>()
        for (i in 0 until n) {
            val key = pairs[i].second.hash to pairs[i].second.colorBits
            val prev = exactMap.put(key, i)
            if (prev != null) union(prev, i)
        }

        // 2) pares cercanos en el tiempo
        val ordered = pairs.indices.sortedBy { pairs[it].first.dateTaken }
        for (a in ordered.indices) {
            val ia = ordered[a]
            val ta = pairs[ia].first.dateTaken
            var b = a + 1
            while (b < ordered.size) {
                val ib = ordered[b]
                val tb = pairs[ib].first.dateTaken
                if (tb - ta > SIMILAR_WINDOW_MS) break
                if (find(ia) != find(ib) && isSimilar(pairs[ia].second, pairs[ib].second)) {
                    union(ia, ib)
                }
                b++
            }
        }

        // 3) componentes conexas → grupos
        val components = HashMap<Int, MutableList<MediaItem>>()
        for (i in 0 until n) {
            components.getOrPut(find(i)) { mutableListOf() }.add(pairs[i].first)
        }

        return components.values
            .filter { it.size > 1 }
            .map { comp ->
                val original = comp.sortedWith(
                    compareByDescending<MediaItem> { it.width.toLong() * it.height.toLong() }
                        .thenBy { it.dateTaken }
                ).first()
                val dups = comp.filter { it.id != original.id }.sortedBy { it.dateTaken }
                DuplicateGroup(original = original, duplicates = dups)
            }
            .sortedByDescending { it.duplicateCount }
    }

    private fun isSimilar(a: MediaHashEntity, b: MediaHashEntity): Boolean {
        val dist = java.lang.Long.bitCount(a.hash xor b.hash)
        if (dist > SIMILAR_MAX_DISTANCE) return false
        fun diff(shift: Int): Int =
            kotlin.math.abs(((a.colorBits shr shift) and 3) - ((b.colorBits shr shift) and 3))
        return diff(4) <= 1 && diff(2) <= 1 && diff(0) <= 1
    }

    // ------------------------------------------------------------- utilidades

    private fun isWhatsApp(item: MediaItem): Boolean =
        item.relativePath.contains("whatsapp", ignoreCase = true)

    private fun monthKey(millis: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(Locale.US, "%04d_%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    private fun parseMonthKey(key: String): Pair<Int, Int> {
        val parts = key.split("_")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        return year to month
    }

    private fun sameMonth(millis: Long, year: Int, month: Int): Boolean {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        return c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month
    }

    private fun sameMonthDay(millis: Long, now: Calendar): Boolean {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        return c.get(Calendar.MONTH) == now.get(Calendar.MONTH) &&
            c.get(Calendar.DAY_OF_MONTH) == now.get(Calendar.DAY_OF_MONTH)
    }

    private fun toYear(millis: Long): Int =
        Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR)

    private fun monthTitle(month: Int, year: Int): String {
        val cal = Calendar.getInstance().apply { clear(); set(year, month, 1) }
        val name = SimpleDateFormat("MMMM yyyy", res().configuration.locales[0]).format(cal.time)
        return name.replaceFirstChar { it.uppercaseChar() }
    }

    private fun parseMonthId(id: String): Pair<Int, Int> {
        val parts = id.split("_")
        val year = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val month = (parts.getOrNull(2)?.toIntOrNull() ?: 1) - 1
        return year to month
    }
}
