# Snap Cull

Aplicación Android nativa (Kotlin + Jetpack Compose) para limpiar la galería estilo *Tinder*:
desliza a la derecha para **conservar** y a la izquierda para **enviar a la papelera**.
Procesamiento **100 % local**: ninguna foto ni metadato sale del dispositivo.

## Funcionalidades

- **Mazos de revisión**: Todos, Por fecha (todos los meses agrupados por año), WhatsApp,
  Por tipo (animaciones GIF/WebP animado, stickers, capturas, probables memes, descargas),
  Vídeos pesados, En este día, Duplicados y Posiblemente borrosas.
- **Swipe en tarjeta** (60 fps, transformaciones GPU) con **Deshacer** (historial 10),
  zoom por pellizco/doble toque y **vista a pantalla completa** al tocar una foto.
- **Modo rejilla** configurable: 1 (deslizar) · 2 · 4 · 6 fotos por pantalla, cada una con
  sus botones **Detalle / Borrar / Conservar**.
- **Vídeos**: reproducción en bucle silencioso con audio activable; fallback a reproductor
  externo si el códec no es compatible (HEVC).
- **Filtros rápidos plegables**: tipo (fotos/vídeos), tamaño (>10 MB, >50 MB), año y mes.
- **Borrado seguro**: cola de revisión con cuadrícula, desmarcar, espacio a liberar y
  diálogo nativo del sistema (`MediaStore.createTrashRequest`) en lotes de hasta 200 URIs;
  en Android 10 borrado con confirmación por ítem.
- **Detección de duplicados de fotos** por hash perceptual (dHash + color medio),
  conservando la original más antigua; escaneo incremental cacheado.
- **Detección de fotos borrosas** (varianza del laplaciano) con sensibilidad ajustable.
- **Persistencia** del estado de cada elemento en Room (pending/keep/trash_queued/deleted)
  para reanudar sin repetir fotos.
- **Ajustes**: reiniciar progreso/análisis, tema claro/oscuro/sistema, sensibilidad del
  swipe y de borrosas, fotos por pantalla.
- **Permisos** granulares por versión de Android (incluido acceso parcial en Android 14+),
  aviso de papelera y de copias en Google Fotos.

## Tecnología

- Kotlin 2.0 · Jetpack Compose (Material 3) · Navigation Compose
- Room 2.6 (persistencia) · Coil 3 (imágenes) · Media3 ExoPlayer 1.6 (vídeo)
- minSdk 29 (Android 10) · target/compileSdk 35
- Gradle 8.11 · AGP 8.7

## Compilar

Requisitos: JDK 17 y Android SDK (API 35).

```bash
# Windows
gradlew.bat assembleDebug

# Linux / macOS
./gradlew assembleDebug
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`.

Para una **release firmada** hay que crear `keystore.properties` (no versionado) con
`storeFile`, `storePassword`, `keyAlias`, `keyPassword`; después `gradlew assembleRelease`.

## Estructura

```
app/src/main/java/com/snapcull/app/
├── data/          MediaStore, Room (estado, hashes, nitidez), ajustes
├── domain/        agregación de mazos, duplicados, borrosas, clasificación por tipo
└── ui/            onboarding, mazos, swipe/rejilla, revisión, ajustes, tema
```
