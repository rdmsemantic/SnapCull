# Especificación Funcional y Técnica: Swipe Wipe (Android)

**Versión:** 1.0  
**Plataforma objetivo:** Android (API 29 / Android 10 en adelante; recomendado API 33+ para permisos granulares)  
**Enfoque arquitectónico:** Aplicación híbrida (Frontend Web en HTML/CSS/JS + **Capacitor** como contenedor y puente nativo hacia Android `MediaStore`)

---

## 1. Resumen Ejecutivo y Justificación Técnica

El objetivo es construir una aplicación de limpieza de galería estilo *Tinder* (deslizar a la izquierda para marcar para borrado, derecha para conservar) para **uso real y diario en Android**.

### ¿Por qué no 100% navegador (PWA)?
Los navegadores en Android bloquean el borrado real de archivos en la galería del sistema y carecen de integración fiable con `MediaStore` y la papelera del sistema operativo.  
Por ello, la arquitectura recomendada reutiliza **100% del desarrollo UI/UX en HTML/CSS/JS** empaquetado con **Capacitor**, delegando únicamente las operaciones críticas de sistema (lectura eficiente, miniaturas y borrado seguro) a un **plugin nativo ligero en Kotlin**.

---

## 2. Arquitectura del Sistema

```text
+-------------------------------------------------------+
|              Capa Web (HTML / CSS / JS)               |
|  - Motor de gestos (Pointer Events + requestAnimFrame)|
|  - Cola de tarjetas virtualizada (max 3-5 en DOM)     |
|  - Gestión de estado y progreso (IndexedDB)           |
|  - UI de revisión de lote antes de borrar             |
+---------------------------+---------------------------+
                            | Capacitor Bridge (JSON / IPC)
+---------------------------v---------------------------+
|            Capa Nativa Android (Kotlin)               |
|  - Gestión de permisos (READ_MEDIA_IMAGES/VIDEO)      |
|  - Consultas paginadas a MediaStore                   |
|  - Generación/caché de miniaturas (ContentResolver)   |
|  - Borrado seguro: MediaStore.createTrashRequest()    |
+-------------------------------------------------------+
```

---

## 3. Requisitos Funcionales (MVP)

### RF-01: Permisos y Onboarding
* Solicitar permisos de acceso a galería según versión de Android:
  * **Android 14+ (API 34+):** Soportar acceso parcial (`READ_MEDIA_VISUAL_USER_SELECTED`) además del completo.
  * **Android 13 (API 33):** `READ_MEDIA_IMAGES` y `READ_MEDIA_VIDEO`.
  * **Android 10–12 (API 29–32):** `READ_EXTERNAL_STORAGE`.
* Explicar claramente al usuario qué implica el borrado (uso de la papelera de Android y aclaración sobre copias en Google Fotos).

### RF-02: Agrupación en Mazos (Decks)
* Permitir elegir lotes de revisión:
  * **Por mes / año** (ej. *Diciembre 2026*).
  * **Capturas de pantalla** (filtrado por ruta/bucket `Screenshots`).
  * **Vídeos pesados** (ordenados por tamaño descendente).
  * **En este día** (mismo día/mes de años anteriores).
* Mostrar progreso del mazo (`revisadas / total` y espacio potencial recuperable en MB/GB).

### RF-03: Interacción de Tarjetas (Swipe Engine)
* **Deslizar derecha (Conservar):** marca el `mediaId` como revisado/conservado y avanza.
* **Deslizar izquierda (Eliminar):** añade el `mediaId` a la **cola de borrado** (no borra al instante).
* **Deshacer (Undo):** revierte la última decisión con animación inversa (historial mínimo de 10 acciones).
* **Controles alternativos accesibles:** botones físicos en pantalla (Deshacer, Borrar, Conservar, Información/Zoom).
* **Soporte multimedia:** previsualización de fotos (con pellizco/tap para ampliar) y reproducción silenciosa en bucle para vídeos con opción de activar audio.

### RF-04: Revisión y Borrado por Lotes (Confirmación Segura)
* Pantalla de **Resumen de cola de borrado** accesible en cualquier momento y obligatoria al terminar el mazo.
* Cuadrícula de miniaturas marcadas permitiendo **desmarcar** elementos antes de confirmar.
* Cálculo total de espacio a liberar antes de ejecutar.
* Al confirmar, invocar el diálogo nativo del sistema operativo (`createTrashRequest` en API 30+).

### RF-05: Persistencia de Sesión
* Guardar en `IndexedDB` el estado de cada `mediaId` (`pending`, `keep`, `trash_queued`, `deleted`) para cerrar y retomar sin repetir fotos.

---

## 4. Requisitos No Funcionales y Rendimiento

* **Fluidez:** Animaciones de arrastre a **60 fps** usando exclusivamente propiedades compuestas por GPU (`transform`, `opacity`).
* **Gestión de Memoria (Crítico):**
  * Mantener en el DOM solo la tarjeta activa y 2 siguientes en precarga.
  * Solicitar miniaturas redimensionadas (ej. `1080px` ancho máx.) desde la capa nativa en lugar de cargar imágenes originales de 12–50 MP.
  * Liberar recursos (`revokeObjectURL` / pausar `<video>`) inmediatamente al descartar la tarjeta del stack.
* **Seguridad y Privacidad:** Procesamiento 100% local. Cero subida de imágenes o metadatos a servidores externos.

---

## 5. Contrato Técnico: Bridge JS ↔ Kotlin (Capacitor Plugin)

Definición de la interfaz del plugin nativo `GalleryCleanerPlugin`.

### 5.1. `checkPermissions()` / `requestPermissions()`
Devuelve el estado actual de lectura multimedia.
```json
{
  "status": "granted" | "partial" | "denied",
  "images": true,
  "videos": true
}
```

### 5.2. `getDecksSummary()`
Devuelve los mazos disponibles agrupados en nativo mediante consultas `MediaStore` con `COUNT` y `SUM(SIZE)`.
```json
{
  "decks": [
    {
      "id": "month_2026_12",
      "title": "Diciembre 2026",
      "type": "month",
      "count": 142,
      "totalBytes": 584920112
    },
    {
      "id": "screenshots",
      "title": "Capturas de pantalla",
      "type": "bucket",
      "count": 89,
      "totalBytes": 92310400
    }
  ]
}
```

### 5.3. `getMediaBatch({ deckId, offset, limit })`
Obtiene páginas de ítems (ej. `limit: 20`) para no saturar memoria ni el bridge IPC.
```json
{
  "items": [
    {
      "id": "104523",
      "uri": "content://media/external/images/media/104523",
      "previewUrl": "capacitor://localhost/_capacitor_content_/...",
      "mimeType": "image/jpeg",
      "sizeBytes": 3420102,
      "dateTaken": 1767196800000,
      "width": 3024,
      "height": 4032,
      "durationMs": 0
    }
  ],
  "hasMore": true
}
```

### 5.4. `requestTrashItems({ ids: string[] })`
* **Android 11+ (API 30+):** Construye `IntentSender` con `MediaStore.createTrashRequest(contentResolver, uris, true)` y lanza el diálogo nativo del sistema.
* **Android 10 (API 29):** Ejecuta borrado o captura `RecoverableSecurityException` para solicitar confirmación por ítem.
* Respuesta esperada:
```json
{
  "success": true,
  "trashedCount": 24,
  "cancelledByUser": false,
  "freedBytes": 84120390
}
```

---

## 6. Consideraciones de la Plataforma Android

1. **Google Fotos / Nube:** Si el usuario borra una foto respaldada en la nube usando `MediaStore`, en algunos dispositivos solo se elimina la copia local mientras el respaldo en la nube permanece (o viceversa según la integración de Google Fotos con la papelera de Android). Mostrar un aviso informativo la primera vez.
2. **Límite de IPC en `createTrashRequest`:** Evitar enviar lotes gigantes (ej. > 500–1000 URIs en una sola llamada) para prevenir excepciones `TransactionTooLargeException`. Si la cola supera los 200 elementos, dividir automáticamente en sub-lotes.
3. **Orientación EXIF:** La capa nativa debe devolver miniaturas con la rotación EXIF ya aplicada para evitar imágenes giradas en el WebView.
4. **Vídeos HEVC:** En dispositivos antiguos, verificar que el WebView soporte decodificación o mostrar miniatura estática + botón «Abrir en reproductor externo» si `video.onerror` salta.

---

## 7. Estructura de Proyecto Sugerida

```text
/
├── www/                       # Frontend HTML / CSS / JS
│   ├── index.html
│   ├── css/
│   │   ├── app.css
│   │   └── cards.css          # Estilos GPU-accelerated para swipe
│   └── js/
│       ├── app.js             # Enrutamiento de vistas y eventos UI
│       ├── swipe-engine.js    # Pointer Events, física y umbrales
│       ├── store.js           # IndexedDB (progreso y cola de borrado)
│       └── gallery-bridge.js  # Wrapper sobre Capacitor.Plugins.GalleryCleaner
├── android/                   # Proyecto nativo generado por Capacitor
│   └── app/src/main/java/.../
│       └── GalleryCleanerPlugin.kt
├── capacitor.config.json
└── package.json
```

---

## 8. Plan de Implementación por Fases

1. **Fase 1 — Frontend y Motor de Gestos (Web):**
   * Implementar `swipe-engine.js`, virtualización de tarjetas, deshacer y persistencia en `IndexedDB` usando datos *mock*.
2. **Fase 2 — Contenedor Capacitor y Plugin Nativo:**
   * Crear `GalleryCleanerPlugin.kt` con permisos, listado paginado de `MediaStore` y generación de miniaturas optimizadas.
3. **Fase 3 — Flujo de Borrado Seguro y Edge Cases:**
   * Integrar `MediaStore.createTrashRequest()`, particionamiento de lotes grandes, manejo de `partial` access en Android 14+ y pruebas con vídeos pesados.
4. **Fase 4 — QA y Optimización:**
   * Perfilado de memoria con Android Studio Profiler en mazos de +1.000 elementos.