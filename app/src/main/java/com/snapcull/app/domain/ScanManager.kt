package com.snapcull.app.domain

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.snapcull.app.MainActivity
import com.snapcull.app.R
import com.snapcull.app.SnapCullApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Tipos de análisis pesados que pueden ejecutarse en segundo plano. */
enum class ScanType(
    val workName: String,
    val progressNotifId: Int,
    @StringRes val titleRes: Int,
    val openDeckId: String,
) {
    DUPLICATES("scan_duplicates", 2001, R.string.deck_duplicates, "duplicates"),
    BLURRY("scan_blurry", 2002, R.string.cat_blurry, "type_blurry"),
    FACES("scan_faces", 2003, R.string.scan_faces_title, "type_portraits"),
    TYPES("scan_types", 2004, R.string.scan_types_title, "type"),
}

/**
 * Gestiona los escaneos en segundo plano (WorkManager + notificación de progreso).
 * El estado en memoria permite a la UI mostrar el progreso y enterarse al terminar.
 */
class ScanManager(private val app: Application) {

    private val _running = MutableStateFlow<Set<ScanType>>(emptySet())
    val running: StateFlow<Set<ScanType>> = _running

    private val _progress = MutableStateFlow<Map<ScanType, Pair<Int, Int>>>(emptyMap())
    val progress: StateFlow<Map<ScanType, Pair<Int, Int>>> = _progress

    @Volatile
    private var lastNotifyAt = 0L

    init {
        createChannel()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = app.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    app.getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = app.getString(R.string.notif_channel_name)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun enqueue(type: ScanType) {
        if (type in _running.value) return
        val request = OneTimeWorkRequestBuilder<ScanWorker>()
            .setInputData(workDataOf(KEY_TYPE to type.name))
            .addTag(type.workName)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(type.workName, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(type: ScanType) {
        WorkManager.getInstance(app).cancelUniqueWork(type.workName)
    }

    /** Serializa los escaneos pesados: solo uno se ejecuta a la vez. */
    suspend fun <T> runExclusive(block: suspend () -> T): T = scanMutex.withLock { block() }

    fun markStarted(type: ScanType) {
        _running.update { it + type }
        _progress.update { it - type }
    }

    fun reportProgress(type: ScanType, done: Int, total: Int) {
        _progress.update { it + (type to (done to total)) }
        val now = SystemClock.elapsedRealtime()
        if (done >= total || now - lastNotifyAt >= 500L) {
            lastNotifyAt = now
            safeNotify(type.progressNotifId, buildProgressNotification(type, done, total))
        }
    }

    fun markFinished(type: ScanType) {
        _running.update { it - type }
        _progress.update { it - type }
        runCatching { NotificationManagerCompat.from(app).cancel(type.progressNotifId) }
    }

    fun safeNotify(id: Int, notification: Notification) {
        if (!canPostNotifications()) return
        runCatching { NotificationManagerCompat.from(app).notify(id, notification) }
    }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun foregroundInfo(type: ScanType, done: Int, total: Int): ForegroundInfo {
        val notif = buildProgressNotification(type, done, total)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                type.progressNotifId,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(type.progressNotifId, notif)
        }
    }

    fun buildProgressNotification(type: ScanType, done: Int, total: Int): Notification {
        val typeTitle = app.getString(type.titleRes)
        val pct = if (total > 0) (done * 100 / total).coerceIn(0, 100) else 0
        val open = openAppIntent(type.openDeckId)
        return NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(app.getString(R.string.notif_scanning, typeTitle))
            .setContentText(app.getString(R.string.notif_progress, done, total))
            .setProgress(100, pct, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .addAction(0, app.getString(R.string.cancel), cancelScanIntent(type))
            .build()
    }

    fun buildCompleteNotification(type: ScanType): Notification {
        val typeTitle = app.getString(type.titleRes)
        return NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(app.getString(R.string.notif_complete_title))
            .setContentText(app.getString(R.string.notif_complete_text, typeTitle))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openAppIntent(type.openDeckId))
            .build()
    }

    private fun openAppIntent(openDeckId: String): PendingIntent {
        val intent = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DECK, openDeckId)
        }
        return PendingIntent.getActivity(
            app,
            openDeckId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancelScanIntent(type: ScanType): PendingIntent {
        val intent = Intent(app, CancelScanReceiver::class.java).apply {
            action = ACTION_CANCEL_SCAN
            putExtra(KEY_TYPE, type.name)
        }
        return PendingIntent.getBroadcast(
            app,
            type.ordinal + 1000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "snapcull_scan"
        const val KEY_TYPE = "type"
        const val EXTRA_OPEN_DECK = "open_deck"
        const val ACTION_CANCEL_SCAN = "com.snapcull.app.action.CANCEL_SCAN"
        private val scanMutex = Mutex()
    }
}

/** Worker que ejecuta el rastreo en segundo plano con notificación en primer plano. */
class ScanWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val type = inputData.getString(ScanManager.KEY_TYPE)
            ?.let { name -> ScanType.entries.firstOrNull { it.name == name } }
            ?: return Result.failure()
        val app = applicationContext as SnapCullApplication
        val manager = app.scanManager
        val aggregator = app.deckAggregator

        manager.markStarted(type)
        setForeground(manager.foregroundInfo(type, 0, 0))

        return try {
            manager.runExclusive {
                val onProgress: (Int, Int) -> Unit = { done, total ->
                    manager.reportProgress(type, done, total)
                }
                when (type) {
                    ScanType.DUPLICATES -> aggregator.scanDuplicates(onProgress = onProgress)
                    ScanType.BLURRY -> aggregator.scanBlurry(onProgress = onProgress)
                    ScanType.FACES -> aggregator.scanFaces(onProgress = onProgress)
                    ScanType.TYPES -> aggregator.scanTypes(onProgress = onProgress)
                }
            }
            manager.markFinished(type)
            manager.safeNotify(type.progressNotifId + 100, manager.buildCompleteNotification(type))
            Result.success()
        } catch (ce: CancellationException) {
            manager.markFinished(type)
            throw ce
        } catch (t: Throwable) {
            manager.markFinished(type)
            Result.failure()
        }
    }
}

/** Acción "Cancelar" de la notificación de progreso. */
class CancelScanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val type = intent.getStringExtra(ScanManager.KEY_TYPE)
            ?.let { name -> ScanType.entries.firstOrNull { it.name == name } }
            ?: return
        val app = context.applicationContext as? SnapCullApplication ?: return
        app.scanManager.cancel(type)
    }
}
