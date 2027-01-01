# Snap Cull — instrucciones de proyecto

Repositorio: https://github.com/rdmsemantic/SnapCull (público, rama `main`).
App Android nativa: Kotlin + Jetpack Compose (ver `README.md`).

## Versión y releases

- La versión vive en **`version.properties`** (`VERSION_NAME`, `VERSION_CODE`).
  **No editar a mano** `versionCode` / `versionName` en `app/build.gradle.kts`: los lee de ahí.
- Cuando el usuario pida publicar una nueva versión/release ("publica una release",
  "sube una nueva versión", "publica release", etc.), ejecutar:

  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts\release.ps1 -Bump patch
  ```

  - `-Bump patch` por defecto; usar `-Bump minor` o `-Bump major` si el usuario lo indica.
  - `-Version x.y.z` para fijar una versión concreta.
  - `-Notes "..."` para notas del release; si se omite se generan desde los commits.
  - `-NoPush` para compilar/preparar el APK sin publicar.

- El script hace todo: incrementa versión, compila `assembleRelease`, copia el APK a
  `dist/SnapCull-v<ver>.apk` (ignorado por Git), commit `Release v<ver>`, tag `v<ver>`,
  `git push` y `gh release create ... --latest` con el APK como asset.

## Reglas

- **Nunca** subir APKs ni la carpeta `dist/` al repositorio; los binarios solo van como
  assets de GitHub Releases.
- **No** subir secretos: `keystore/`, `keystore.properties`, `local.properties` están en
  `.gitignore` y no deben versionarse.
- Autenticación de herramientas: Git Credential Manager (`git push`) y GitHub CLI
  (`gh`, autenticado como `rdmsemantic`).
- Publicar releases **solo** cuando el usuario lo pida explícitamente.
