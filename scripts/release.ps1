<#
.SYNOPSIS
    Publica una nueva versión de Snap Cull en GitHub Releases.

.DESCRIPTION
    1. Incrementa la versión (version.properties) según -Bump o fija -Version.
    2. Compila la release (gradlew assembleRelease).
    3. Copia el APK a dist/SnapCull-v<versión>.apk.
    4. Commit + tag v<versión> + push a origin/main.
    5. Crea el Release en GitHub con gh CLI y sube el APK como asset.

.EXAMPLE
    .\scripts\release.ps1                 # bump patch (0.1.0 -> 0.1.1)
    .\scripts\release.ps1 -Bump minor     # bump minor
    .\scripts\release.ps1 -Bump major
    .\scripts\release.ps1 -Version 1.0.0  # versión explícita
    .\scripts\release.ps1 -Notes "..."    # notas personalizadas
    .\scripts\release.ps1 -NoPush         # solo compila y prepara el APK (sin commit/push/release)
#>
param(
    [ValidateSet("patch", "minor", "major")]
    [string]$Bump = "patch",
    [string]$Version = "",
    [string]$Notes = "",
    [switch]$NoPush
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# --- 0. Herramientas --------------------------------------------------------
if (-not $env:JAVA_HOME) {
    $candidate = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
    if (Test-Path $candidate) { $env:JAVA_HOME = $candidate }
    else { throw "JAVA_HOME no definido. Instala/define JDK 17." }
}
$gh = (Get-Command gh -ErrorAction SilentlyContinue).Source
if (-not $gh) {
    $candidate = Join-Path $env:ProgramFiles "GitHub CLI\gh.exe"
    if (Test-Path $candidate) { $gh = $candidate }
}
if (-not $NoPush -and -not $gh) { throw "No se encuentra gh CLI. Instala GitHub CLI." }

# --- 1. Leer versión actual -------------------------------------------------
$props = @{}
Get-Content (Join-Path $root "version.properties") | ForEach-Object {
    if ($_ -match "^\s*([A-Z_]+)\s*=\s*(.+?)\s*$") { $props[$Matches[1]] = $Matches[2] }
}
$curName = $props["VERSION_NAME"]
$curCode = [int]$props["VERSION_CODE"]

# --- 2. Calcular nueva versión ---------------------------------------------
if ($Version -ne "") {
    $newName = $Version
} else {
    $p = $curName.Split('.')
    $major = [int]$p[0]; $minor = [int]$p[1]; $patch = [int]$p[2]
    switch ($Bump) {
        "major" { $major++; $minor = 0; $patch = 0 }
        "minor" { $minor++; $patch = 0 }
        default { $patch++ }
    }
    $newName = "$major.$minor.$patch"
}
$newCode = $curCode + 1
$tag = "v$newName"

$remoteTag = git ls-remote --tags origin "refs/tags/$tag" 2>$null
if ($remoteTag) { throw "El tag $tag ya existe en el remoto. Usa otra versión." }

Write-Host "==> Version $curName ($curCode) -> $newName ($newCode)"

# --- 3. Escribir version.properties -----------------------------------------
Set-Content -Path (Join-Path $root "version.properties") `
    -Value @("VERSION_NAME=$newName", "VERSION_CODE=$newCode") -Encoding ASCII

# --- 4. Compilar release ----------------------------------------------------
Write-Host "==> Compilando release..."
& .\gradlew.bat assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw "Fallo el build de release" }

$apkSrc = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $apkSrc)) { throw "No se encontró el APK: $apkSrc" }
$distDir = Join-Path $root "dist"
New-Item -ItemType Directory -Force -Path $distDir | Out-Null
$assetName = "SnapCull-$tag.apk"
$assetPath = Join-Path $distDir $assetName
Copy-Item $apkSrc $assetPath -Force
Write-Host "==> APK: $assetPath ($([math]::Round((Get-Item $assetPath).Length / 1MB, 2)) MB)"

if ($NoPush) {
    Write-Host "==> NoPush: no se hace commit/push/release."
    return
}

# --- 5. Commit + sincronizar + tag + push ----------------------------------
git add version.properties
git diff --cached --quiet
if ($LASTEXITCODE -ne 0) {
    git commit -m "Release $tag" | Out-Null
} else {
    Write-Host "==> version.properties sin cambios; se omite commit."
}
# Integrar posibles commits hechos en GitHub antes de subir
git pull --rebase origin main
if ($LASTEXITCODE -ne 0) { throw "Fallo git pull --rebase" }
git tag -f -a $tag -m "Snap Cull $tag"
git push origin main
if ($LASTEXITCODE -ne 0) { throw "Fallo git push de main" }
git push origin $tag
if ($LASTEXITCODE -ne 0) { throw "Fallo git push del tag" }

# --- 6. Notas del release ---------------------------------------------------
if (-not $Notes) {
    $prev = git tag --sort=-v:refname | Where-Object { $_ -ne $tag } | Select-Object -First 1
    $range = if ($prev) { "$prev..$tag" } else { $tag }
    $log = git log $range --pretty=format:"- %s" --no-merges | Where-Object { $_ -notmatch "^Release v" }
    $Notes = "### Cambios`n`n" + ($log -join "`n")
}

# --- 7. Crear Release en GitHub con el APK ----------------------------------
Write-Host "==> Publicando release $tag en GitHub..."
& $gh release create $tag $assetPath --title "Snap Cull $tag" --notes $Notes --latest
if ($LASTEXITCODE -ne 0) { throw "Fallo gh release create" }

Write-Host ""
Write-Host "Release publicada: https://github.com/rdmsemantic/SnapCull/releases/tag/$tag"
