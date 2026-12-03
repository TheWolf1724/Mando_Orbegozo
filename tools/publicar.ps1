# Mando Orbegozo — Autor: TheWolf1724
# Compila la APK firmada, publica la versión en GitHub Releases y deja solo las 3 más recientes.
# Requiere: cambios en commit y subidos, JAVA_HOME y el token en $env:GH_TOKEN (no se guarda).
# -SoloCompilar genera release\MandoOrbegozo-X.Y.Z.apk sin tocar GitHub.
param(
    [switch]$SoloCompilar,
    [int]$Mantener = 3
)
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$raiz = Split-Path -Parent $PSScriptRoot
$repo = 'TheWolf1724/Mando_Orbegozo'
Set-Location $raiz

if ($Mantener -lt 1) { throw 'Hay que mantener al menos una publicación.' }
$gradle = Get-Content app\build.gradle.kts -Raw -Encoding UTF8
if ($gradle -notmatch 'versionName\s*=\s*"(\d+\.\d+\.\d+)"') { throw 'No se encuentra versionName.' }
$version = $Matches[1]
$etiqueta = "v$version"
if (-not (Test-Path "$env:USERPROFILE\.mandoorbegozo\keystore.properties")) { throw 'Falta la clave de firma.' }

if (-not $SoloCompilar) {
    if (-not $env:GH_TOKEN) { throw 'Falta $env:GH_TOKEN.' }
    if (git status --porcelain) { throw 'Hay cambios sin commit.' }
    git fetch -q origin main
    if ((git rev-parse HEAD) -ne (git rev-parse origin/main)) { throw 'La rama local y origin/main no coinciden: haz push antes.' }
}

& .\gradlew.bat testDebugUnitTest assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw 'Han fallado las pruebas o la compilación.' }
New-Item -ItemType Directory -Force release | Out-Null
$apk = Join-Path $raiz "release\MandoOrbegozo-$version.apk"
Copy-Item app\build\outputs\apk\release\app-release.apk $apk -Force
$sha = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()
Write-Host "APK: $apk"
Write-Host "SHA-256: $sha"
if ($SoloCompilar) { return }

$cabeceras = @{ Authorization = "Bearer $env:GH_TOKEN"; Accept = 'application/vnd.github+json'; 'User-Agent' = 'MandoOrbegozo' }
$api = "https://api.github.com/repos/$repo"

$cambios = Get-Content CHANGELOG.md -Raw -Encoding UTF8
$patron = '(?ms)^## ' + [regex]::Escape($version) + '\s*$(.*?)(?=^## |\z)'
if ($cambios -notmatch $patron) { throw "CHANGELOG.md no tiene la sección $version." }
$cuerpo = @{ tag_name = $etiqueta; target_commitish = (git rev-parse HEAD); name = "Mando Orbegozo $version"; body = $Matches[1].Trim(); draft = $true } | ConvertTo-Json
# Se crea en borrador y se publica con la APK ya subida: la app nunca ve una versión a medias.
$nueva = Invoke-RestMethod "$api/releases" -Method Post -Headers $cabeceras -Body ([Text.Encoding]::UTF8.GetBytes($cuerpo)) -ContentType 'application/json'
try {
$subida = "https://uploads.github.com/repos/$repo/releases/$($nueva.id)/assets?name=MandoOrbegozo-$version.apk"
$adjunto = Invoke-RestMethod $subida -Method Post -Headers $cabeceras -InFile $apk -ContentType 'application/vnd.android.package-archive'
if ($adjunto.digest -and $adjunto.digest -ne "sha256:$sha") { throw 'La huella del adjunto no coincide; se borra el borrador.' }
Invoke-RestMethod "$api/releases/$($nueva.id)" -Method Patch -Headers $cabeceras -Body '{"draft":false,"make_latest":"true"}' -ContentType 'application/json' | Out-Null
} catch {
    # No dejar borradores huérfanos.
    try {
        # Solo se borra si sigue en borrador (pudo publicarse y perderse la respuesta).
        if ((Invoke-RestMethod "$api/releases/$($nueva.id)" -Headers $cabeceras).draft) {
            Invoke-RestMethod "$api/releases/$($nueva.id)" -Method Delete -Headers $cabeceras | Out-Null
        }
    } catch { Write-Warning 'No se pudo borrar el borrador.' }
    throw
}
Write-Host "Publicada $etiqueta."

# Solo quedan las $Mantener publicaciones más recientes; las anteriores se borran con su etiqueta.
$todas = Invoke-RestMethod "$api/releases?per_page=100" -Headers $cabeceras
$sobran = @($todas | ForEach-Object { $_ } | Where-Object { -not $_.draft -and $_.tag_name -match '^v\d+\.\d+\.\d+$' } |
    Sort-Object { [datetime]$_.published_at } -Descending | Select-Object -Skip $Mantener)
foreach ($vieja in $sobran) {
    Invoke-RestMethod "$api/releases/$($vieja.id)" -Method Delete -Headers $cabeceras | Out-Null
    try { Invoke-RestMethod "$api/git/refs/tags/$($vieja.tag_name)" -Method Delete -Headers $cabeceras | Out-Null }
    catch { Write-Warning "No se pudo borrar la etiqueta $($vieja.tag_name)." }
    Write-Host "Borrada la publicación antigua $($vieja.tag_name)."
}
