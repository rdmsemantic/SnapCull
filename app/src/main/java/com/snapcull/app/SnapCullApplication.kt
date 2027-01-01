package com.snapcull.app

import android.app.Application
import android.content.res.Resources
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.GifDecoder
import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.SettingsRepository
import com.snapcull.app.data.TrashRepository
import com.snapcull.app.data.db.SnapCullDatabase
import com.snapcull.app.domain.DeckAggregator
import com.snapcull.app.domain.FaceDetector
import com.snapcull.app.domain.ScanManager
import com.snapcull.app.util.localizedResources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Contenedor manual de dependencias (sin framework DI en el MVP).
 * Todos los ViewModels acceden a las dependencias a través de esta Application.
 */
class SnapCullApplication : Application(), SingletonImageLoader.Factory {
    val database: SnapCullDatabase by lazy { SnapCullDatabase.get(this) }
    val mediaStore: MediaStoreRepository by lazy { MediaStoreRepository(this) }
    val trashRepository: TrashRepository by lazy { TrashRepository(this) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val faceDetector: FaceDetector by lazy { FaceDetector(mediaStore, this) }
    val scanManager: ScanManager by lazy { ScanManager(this) }

    val deckAggregator: DeckAggregator by lazy {
        DeckAggregator(mediaStore, database.mediaDao(), settings, {
            localizedResources(this, settings.appLanguage.value.tag)
        }, faceDetector)
    }

    override fun onCreate() {
        super.onCreate()
        settings.applyAppLanguage()
    }

    /**
     * Scope de aplicación para escrituras que NO deben cancelarse al salir de una pantalla
     * (p. ej. guardar una decisión de swipe justo antes de pulsar atrás).
     */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * ImageLoader global de Coil con soporte para GIF / WebP animados
     * (en Coil 3 no viene activado por defecto).
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(GifDecoder.Factory()) }
            .build()
}
