package com.snapcull.app.data

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.provider.MediaStore
import com.snapcull.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Borrado seguro a la papelera del sistema.
 *
 * - Android 11+ (API 30+): diálogo nativo vía [MediaStore.createTrashRequest].
 *   Se particiona en lotes de [MAX_BATCH] URIs para evitar TransactionTooLargeException.
 * - Android 10  (API 29): borrado directo; los elementos que lanzan
 *   RecoverableSecurityException se devuelven para pedir consentimiento por ítem.
 */
class TrashRepository(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    /** API 30+: un PendingIntent por lote (máx. [MAX_BATCH] URIs). */
    fun buildTrashIntents(items: List<MediaItem>): List<PendingIntent> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return items.map { it.uri }
            .chunked(MAX_BATCH)
            .map { chunk -> MediaStore.createTrashRequest(resolver, chunk, true) }
    }

    /** API 29: borrado directo, devolviendo los que requieren consentimiento. */
    suspend fun deleteDirect(items: List<MediaItem>): DirectDeleteResult =
        withContext(Dispatchers.IO) {
            var deleted = 0
            val pendingConsents = mutableListOf<IntentSender>()
            for (item in items) {
                try {
                    val rows = resolver.delete(item.uri, null, null)
                    if (rows > 0) deleted++
                } catch (e: RecoverableSecurityException) {
                    pendingConsents.add(e.userAction.actionIntent.intentSender)
                } catch (t: Throwable) {
                    // No recuperable: se ignora.
                }
            }
            DirectDeleteResult(deleted, pendingConsents)
        }

    companion object {
        const val MAX_BATCH = 200
    }
}

data class DirectDeleteResult(
    val deleted: Int,
    val pendingConsents: List<IntentSender>,
)
