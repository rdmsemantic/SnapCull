package com.snapcull.app.domain

import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.SettingsRepository
import com.snapcull.app.data.db.MediaBlurEntity
import com.snapcull.app.data.db.MediaDao
import com.snapcull.app.data.db.MediaHashEntity
import com.snapcull.app.data.model.Deck
import com.snapcull.app.data.model.DeckType
import com.snapcull.app.data.model.DuplicateGroup
import com.snapcull.app.data.model.MediaItem
import com.snapcull.app.data.model.MediaStatus
import com.snapcull.app.data.model.YearMonths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

const val DECK_DATE = "date"
const val DECK_TYPE = "type"

private val CATEGORY_IDS = mapOf(
    DeckType.GIF to "type_gif",
    DeckType.STICKERS to "type_stickers",
    DeckType.SCREENSHOTS to "type_screenshots",
    DeckType.MEMES to "type_memes",
    DeckType.DOWNLOADS to "type_downloads",
    DeckType.BLURRY to "type_blurry",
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
) {
    private val detector = DuplicateDetector(repo)
    private val typeClassifier = TypeClassifier(repo)
    private val blurDetector = BlurDetector(repo)

    suspend fun getDecks(): List<Deck> = withContext(Dispatchers.IO) {
        val all = repo.allItems()
        val states = dao.all().associate { it.mediaId to it.status }
        val decided = states.filterValues { it != MediaStatus.PENDING.name }.keys
        val now = Calendar.getInstance()
        val decks = mutableListOf<Deck>()

        fun reviewed(items: List<MediaItem>): Int = items.count { it.id in decided }

        // Todos: garantiza que ninguna foto/vídeo indexado sea inalcanzable
        if (all.isNotEmpty()) {
            decks.add(
                Deck(
                    "all", "Todos", "${all.size} elementos",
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
                    "kept", "Conservadas", "${kept.size} elementos",
                    DeckType.KEPT, kept.size, kept.sumOf { it.sizeBytes },
                    reviewed = kept.size,
                )
            )
        }

        // "Por fecha": agrupa el desglose de todos los meses (ver [monthGroups])
        val monthDecks = buildMonthDecks(all, decided)
        if (monthDecks.isNotEmpty()) {
            val years = monthDecks.map { parseMonthId(it.id).first }.distinct()
            val range = if (years.size > 1) " · ${years.min()}–${years.max()}" else ""
            decks.add(
                Deck(
                    DECK_DATE, "Por fecha",
                    "${monthDecks.size} meses$range",
                    DeckType.DATE,
                    monthDecks.sumOf { it.count },
                    monthDecks.sumOf { it.totalBytes },
                    reviewed = monthDecks.sumOf { it.reviewed },
                )
            )
        }

        // WhatsApp (por ruta)
        val wa = all.filter { isWhatsApp(it) }
        if (wa.isNotEmpty()) {
            decks.add(
                Deck("whatsapp", "WhatsApp", "${wa.size} elementos",
                    DeckType.WHATSAPP, wa.size, wa.sumOf { it.sizeBytes },
                    reviewed = reviewed(wa))
            )
        }

        // "Por tipo": agrupa las categorías (ver [typeDecks])
        val typeDecks = typeDecks()
        if (typeDecks.isNotEmpty()) {
            decks.add(
                Deck(
                    DECK_TYPE, "Por tipo",
                    "${typeDecks.size} categorías",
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
                Deck("videos_heavy", "Vídeos pesados", "${videos.size} vídeos",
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
                Deck("on_this_day", "En este día", "${day.size} recuerdos",
                    DeckType.ON_THIS_DAY, day.size, day.sumOf { it.sizeBytes },
                    reviewed = reviewed(day))
            )
        }

        // Duplicados: siempre visible, pero SIN escanear en la carga inicial.
        val hashes = dao.allHashes().associateBy { it.mediaId }
        val analyzed = isAnalyzed(all, hashes)
        val dupGroups = if (analyzed) groupsFrom(all, hashes) else emptyList()
        val dupCount = dupGroups.sumOf { it.duplicateCount }
        val subtitle = when {
            !analyzed -> "Buscar fotos duplicadas"
            dupCount > 0 -> "$dupCount fotos duplicadas"
            else -> "Sin fotos duplicadas"
        }
        decks.add(
            Deck(
                "duplicates", "Duplicados", subtitle,
                DeckType.DUPLICATES, dupCount,
                dupGroups.sumOf { g -> g.duplicates.sumOf { it.sizeBytes } },
                reviewed = dupGroups.sumOf { g -> g.duplicates.count { it.id in decided } },
            )
        )

        decks
    }

    suspend fun itemsFor(deck: Deck): List<MediaItem> = withContext(Dispatchers.IO) {
        val all = repo.allItems()
        when (deck.type) {
            DeckType.ALL -> all
            DeckType.DATE, DeckType.TYPE -> emptyList()
            DeckType.KEPT -> {
                val keptIds = dao.byStatus(MediaStatus.KEEP.name).map { it.mediaId }.toSet()
                all.filter { it.id in keptIds }
            }
            DeckType.MONTH -> {
                val (y, m) = parseMonthId(deck.id)
                all.filter { it.dateTaken > 0 && sameMonth(it.dateTaken, y, m) }
            }
            DeckType.GIF, DeckType.STICKERS, DeckType.SCREENSHOTS,
            DeckType.MEMES, DeckType.DOWNLOADS ->
                typeClassifier.categoriesFor(all)[deck.type] ?: emptyList()
            DeckType.BLURRY -> {
                val blurMap = dao.allBlur().associateBy { it.mediaId }
                if (isBlurAnalyzed(all, blurMap)) {
                    blurryItemsFrom(all, blurMap, settings.blurSensitivity.value.threshold)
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
        val decks = buildMonthDecks(repo.allItems(), decidedIds())
        decks
            .groupBy { parseMonthId(it.id).first }
            .toSortedMap(compareByDescending { it })
            .map { (year, list) -> YearMonths(year, list) }
    }

    /** Categorías de "Por tipo" (solo las que tienen contenido), en orden fijo. */
    suspend fun typeDecks(): List<Deck> = withContext(Dispatchers.IO) {
        val all = repo.allItems()
        val decided = decidedIds()
        val map = typeClassifier.categoriesFor(all)
        val order = listOf(
            DeckType.GIF, DeckType.STICKERS, DeckType.SCREENSHOTS,
            DeckType.MEMES, DeckType.DOWNLOADS,
        )
        val decks = order.mapNotNull { type ->
            val items = map[type] ?: return@mapNotNull null
            if (items.isEmpty()) return@mapNotNull null
            Deck(
                CATEGORY_IDS.getValue(type), categoryTitle(type),
                "${items.size} elementos", type, items.size, items.sumOf { it.sizeBytes },
                reviewed = items.count { it.id in decided },
            )
        }.toMutableList()

        // Posiblemente borrosas: escaneo bajo demanda (como duplicados)
        val blurMap = dao.allBlur().associateBy { it.mediaId }
        if (isBlurAnalyzed(all, blurMap)) {
            val blurry = blurryItemsFrom(all, blurMap, settings.blurSensitivity.value.threshold)
            decks.add(
                Deck(
                    CATEGORY_IDS.getValue(DeckType.BLURRY), categoryTitle(DeckType.BLURRY),
                    if (blurry.isEmpty()) "Sin fotos borrosas" else "${blurry.size} elementos",
                    DeckType.BLURRY, blurry.size, blurry.sumOf { it.sizeBytes },
                    reviewed = blurry.count { it.id in decided },
                )
            )
        } else {
            decks.add(
                Deck(
                    CATEGORY_IDS.getValue(DeckType.BLURRY), categoryTitle(DeckType.BLURRY),
                    "Analizar", DeckType.BLURRY, 0, 0L,
                )
            )
        }
        decks
    }

    // --------------------------------------------------------------- borrosas

    suspend fun hasAnalyzedBlurry(): Boolean = withContext(Dispatchers.IO) {
        val all = repo.allItems()
        isBlurAnalyzed(all, dao.allBlur().associateBy { it.mediaId })
    }

    suspend fun scanBlurry(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            val all = repo.allItems()
            val cached = dao.allBlur().associateBy { it.mediaId }
            val newScores = blurDetector.computeScores(all, cached, onProgress)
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
            val all = repo.allItems()
            val (y, m) = parseMonthId(id)
            val items = all.filter { it.dateTaken > 0 && sameMonth(it.dateTaken, y, m) }
            if (items.isEmpty()) null
            else Deck(
                id, monthTitle(m, y), "${items.size} elementos",
                DeckType.MONTH, items.size, items.sumOf { it.sizeBytes },
            )
        } else if (id.startsWith("type_")) {
            typeDecks().firstOrNull { it.id == id }
        } else {
            getDecks().firstOrNull { it.id == id }
        }
    }

    private fun categoryTitle(type: DeckType): String = when (type) {
        DeckType.GIF -> "Animaciones (GIF)"
        DeckType.STICKERS -> "Stickers"
        DeckType.SCREENSHOTS -> "Capturas de pantalla"
        DeckType.MEMES -> "Probables memes"
        DeckType.DOWNLOADS -> "Descargas / reenviadas"
        DeckType.BLURRY -> "Posiblemente borrosas"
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
            Deck(id, monthTitle(m, y), "${items.size} elementos",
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
        orphanStates.chunked(500).forEach { dao.deleteStates(it) }
        orphanHashes.chunked(500).forEach { dao.deleteHashes(it) }
        orphanBlur.chunked(500).forEach { dao.deleteBlur(it) }
    }

    /** ¿Se ha analizado ya la galería? (todos los hashes de imagen al día) */
    suspend fun hasAnalyzedDuplicates(): Boolean = withContext(Dispatchers.IO) {
        val all = repo.allItems()
        isAnalyzed(all, dao.allHashes().associateBy { it.mediaId })
    }

    /** Grupos de duplicados a partir de los hashes ya guardados (rápido, sin decodificar). */
    suspend fun duplicateGroups(): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val all = repo.allItems()
        groupsFrom(all, dao.allHashes().associateBy { it.mediaId })
    }

    /**
     * Escanea duplicados: calcula los hashes que falten o estén desactualizados,
     * los persiste y devuelve los grupos resultantes.
     */
    suspend fun scanDuplicates(
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val all = repo.allItems()
        val cached = dao.allHashes().associateBy { it.mediaId }
        val newHashes = detector.computeHashes(all, cached, onProgress)
        if (newHashes.isNotEmpty()) dao.upsertHashes(newHashes)
        groupsFrom(all, dao.allHashes().associateBy { it.mediaId })
    }

    private fun isAnalyzed(items: List<MediaItem>, hashes: Map<Long, MediaHashEntity>): Boolean {
        val images = items.filter { !it.isVideo }
        if (images.isEmpty()) return true
        return images.all { img ->
            val h = hashes[img.id]
            h != null && h.sizeBytes == img.sizeBytes && h.dateTaken == img.dateTaken
        }
    }

    /**
     * Agrupa SOLO imágenes duplicadas (los vídeos quedan excluidos: la
     * detección por metadatos daba falsos positivos y verificarlos exigiría
     * analizar el vídeo completo).
     */
    private fun groupsFrom(
        items: List<MediaItem>,
        hashes: Map<Long, MediaHashEntity>,
    ): List<DuplicateGroup> {
        val images = items.filter { !it.isVideo }

        val imageGroups = images.mapNotNull { item ->
            val h = hashes[item.id] ?: return@mapNotNull null
            if (h.colorBits < 0) return@mapNotNull null // no se pudo hashear
            if (h.sizeBytes != item.sizeBytes || h.dateTaken != item.dateTaken) return@mapNotNull null
            item to (h.hash to h.colorBits)
        }.groupBy({ it.second }, { it.first }).values

        return imageGroups
            .filter { it.size > 1 }
            .map { list ->
                val sorted = list.sortedBy { it.dateTaken }
                DuplicateGroup(original = sorted.first(), duplicates = sorted.drop(1))
            }
            .sortedByDescending { it.duplicateCount }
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
        val name = SimpleDateFormat("MMMM yyyy", Locale("es", "ES")).format(cal.time)
        return name.replaceFirstChar { it.uppercaseChar() }
    }

    private fun parseMonthId(id: String): Pair<Int, Int> {
        val parts = id.split("_")
        val year = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val month = (parts.getOrNull(2)?.toIntOrNull() ?: 1) - 1
        return year to month
    }
}
