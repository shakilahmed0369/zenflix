param(
    [ValidateSet("patch", "minor", "major", "none")]
    [string]$Bump = "patch",
    [string]$Version = "",
    [string]$Notes = "",
    [switch]$DryRun,
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
Set-Location $RepoRoot

function Read-PropertiesFile([string]$Path) {
    $map = @{}
    if (Test-Path $Path) {
        Get-Content $Path | ForEach-Object {
            $line = $_.Trim()
            if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
                $idx = $line.IndexOf("=")
                $map[$line.Substring(0, $idx).Trim()] = $line.Substring($idx + 1).Trim()
            }
        }
    }
    return $map
}

function Get-ApkSignerPath {
    $localProps = Read-PropertiesFile (Join-Path $RepoRoot "local.properties")
    $sdkDir = $localProps["sdk.dir"]
    if (-not $sdkDir) { return $null }
    $sdkDir = $sdkDir.Replace("\:", ":").Replace("\\", "\")
    $buildToolsDir = Join-Path $sdkDir "build-tools"
    if (-not (Test-Path $buildToolsDir)) { return $null }
    $latest = Get-ChildItem $buildToolsDir -Directory | Sort-Object Name -Descending | Select-Object -First 1
    if (-not $latest) { return $null }
    $candidate = Join-Path $latest.FullName "apksigner.bat"
    if (Test-Path $candidate) { return $candidate }
    return $null
}

$versionPropsPath = Join-Path $RepoRoot "version.properties"
if (-not (Test-Path $versionPropsPath)) {
    throw "Missing version.properties at repository root."
}

$props = Read-PropertiesFile $versionPropsPath
$curCode = [int]$props["VERSION_CODE"]
$curName = $props["VERSION_NAME"]

if ($Version) {
    $newName = $Version.Trim().TrimStart("v", "V")
    $newCode = $curCode + 1
} else {
    $parts = $curName.Split(".") | ForEach-Object { [int]$_ }
    if ($parts.Count -ne 3) { throw "VERSION_NAME '$curName' must be MAJOR.MINOR.PATCH" }
    switch ($Bump) {
        "major" { $newName = "$($parts[0] + 1).0.0"; $newCode = $curCode + 1 }
        "minor" { $newName = "$($parts[0]).$($parts[1] + 1).0"; $newCode = $curCode + 1 }
        "patch" { $newName = "$($parts[0]).$($parts[1]).$($parts[2] + 1)"; $newCode = $curCode + 1 }
        "none"  { $newName = $curName; $newCode = $curCode }
    }
}

$tagName = "v$newName"
Write-Host "Current: v$curName (code $curCode)"
Write-Host "Target : $tagName (code $newCode)"

if (-not (Test-Path (Join-Path $RepoRoot "keystore.properties"))) {
    throw "keystore.properties is required so release APKs use the persistent signing key (needed for in-place updates)."
}

if ($DryRun) {
    Write-Host "[DryRun] Skipping file writes, Gradle build, git push, and GitHub release creation."
    exit 0
}

# 1. Write bumped version.properties (UTF-8 without BOM + LF so Linux CI grep works)
[System.IO.File]::WriteAllText(
    $versionPropsPath,
    "VERSION_CODE=$newCode`nVERSION_NAME=$newName`n",
    $Utf8NoBom
)

# 2. Run unit & TV UI tests
if (-not $SkipTests) {
    Write-Host "Running unit tests..."
    & .\gradlew.bat :core:network:testDebugUnitTest :core:ui:testDebugUnitTest :core:player:testDebugUnitTest :app-tv:testDebugUnitTest --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Unit tests failed." }
}

# 3. Build signed release APKs
Write-Host "Building signed release APKs for Mobile & TV ($tagName)..."
& .\gradlew.bat :app-mobile:assembleRelease :app-tv:assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw "Release APK build failed." }

$apkSpecs = @(
    @{ Flavor = "mobile"; Abi = "universal";   File = "app-mobile/build/outputs/apk/release/app-mobile-universal-release.apk" },
    @{ Flavor = "mobile"; Abi = "arm64-v8a";   File = "app-mobile/build/outputs/apk/release/app-mobile-arm64-v8a-release.apk" },
    @{ Flavor = "mobile"; Abi = "armeabi-v7a"; File = "app-mobile/build/outputs/apk/release/app-mobile-armeabi-v7a-release.apk" },
    @{ Flavor = "mobile"; Abi = "x86_64";      File = "app-mobile/build/outputs/apk/release/app-mobile-x86_64-release.apk" },
    @{ Flavor = "tv";     Abi = "universal";   File = "app-tv/build/outputs/apk/release/app-tv-universal-release.apk" },
    @{ Flavor = "tv";     Abi = "arm64-v8a";   File = "app-tv/build/outputs/apk/release/app-tv-arm64-v8a-release.apk" },
    @{ Flavor = "tv";     Abi = "armeabi-v7a"; File = "app-tv/build/outputs/apk/release/app-tv-armeabi-v7a-release.apk" },
    @{ Flavor = "tv";     Abi = "x86_64";      File = "app-tv/build/outputs/apk/release/app-tv-x86_64-release.apk" }
)

$apkSigner = Get-ApkSignerPath
$assetEntries = @()
$uploadPaths = @()
$shaLines = @()
$assetMetaByFile = @{}

foreach ($spec in $apkSpecs) {
    $fullPath = Join-Path $RepoRoot $spec.File
    if (-not (Test-Path $fullPath)) {
        throw "Expected release APK missing: $fullPath"
    }
    if ($apkSigner) {
        & $apkSigner verify --print-certs $fullPath | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Signature verification failed for $fullPath" }
    }
    $item = Get-Item $fullPath
    $hash = (Get-FileHash -Path $fullPath -Algorithm SHA256).Hash.ToLower()
    $mb = [math]::Round($item.Length / (1024 * 1024), 2).ToString("0.00", [System.Globalization.CultureInfo]::InvariantCulture)
    $url = "https://github.com/shakilahmed0369/zenflix/releases/download/$tagName/$($item.Name)"

    $assetEntries += [ordered]@{
        name   = $item.Name
        url    = $url
        size   = $item.Length
        sha256 = $hash
    }
    $uploadPaths += $fullPath
    $shaLines += "$hash  $($item.Name)"
    $assetMetaByFile[$item.Name] = @{ SizeMb = $mb; Sha256 = $hash; Url = $url }
}

# 4. Update docs/update.json fallback manifest
$notesText = if ($Notes) { $Notes } else { "Release $tagName for Zenflix Android Mobile and Android TV." }
$manifest = [ordered]@{
    versionTag     = $tagName
    versionName    = $newName
    releaseNotes   = $notesText
    releasePageUrl = "https://github.com/shakilahmed0369/zenflix/releases/tag/$tagName"
    assets         = $assetEntries
}
$updateJsonPath = Join-Path $RepoRoot "docs/update.json"
$manifestJson = ($manifest | ConvertTo-Json -Depth 4).Replace("`r`n", "`n") + "`n"
[System.IO.File]::WriteAllText($updateJsonPath, $manifestJson, $Utf8NoBom)

# 5. Refresh docs/index.html version tags, sizes, and SHA-256 previews
$indexPath = Join-Path $RepoRoot "docs/index.html"
if (Test-Path $indexPath) {
    $html = Get-Content -Raw $indexPath
    $html = [regex]::Replace($html, 'v\d+\.\d+\.\d+', $tagName)
    foreach ($name in $assetMetaByFile.Keys) {
        $meta = $assetMetaByFile[$name]
        $shortSha = "$($meta.Sha256.Substring(0, 8))...$($meta.Sha256.Substring($meta.Sha256.Length - 5))"
        $escapedName = [regex]::Escape($name)
        $pattern = "(?s)($escapedName""[^>]*>.*?)(?:\d+\.\d+\s*MB)(.*?<code>sha256:)[0-9a-f.]+(</code>)"
        $html = [regex]::Replace($html, $pattern, "`${1}$($meta.SizeMb) MB`${2}$shortSha`${3}")
        if ($name -eq "app-mobile-universal-release.apk") {
            $html = [regex]::Replace($html, '(Phone &amp; Tablet APK \()\d+\.\d+(\s*MB\))', "`${1}$($meta.SizeMb)`${2}")
        }
        if ($name -eq "app-tv-universal-release.apk") {
            $html = [regex]::Replace($html, '(Android TV APK \()\d+\.\d+(\s*MB\))', "`${1}$($meta.SizeMb)`${2}")
        }
    }
    [System.IO.File]::WriteAllText($indexPath, $html)
}

# 6. Commit, tag, push, and create GitHub Release
git add version.properties docs/update.json docs/index.html
git commit -m "Release $tagName"
if ($LASTEXITCODE -ne 0) { throw "Git commit failed." }

git tag -a $tagName -m "Zenflix $tagName"
if ($LASTEXITCODE -ne 0) { throw "Git tag creation failed." }

git push origin master
if ($LASTEXITCODE -ne 0) { throw "Git push master failed." }

git push origin $tagName
if ($LASTEXITCODE -ne 0) { throw "Git push tag failed." }

$shaFile = Join-Path $env:TEMP "zenflix-$tagName-SHA256SUMS.txt"
[System.IO.File]::WriteAllText($shaFile, ($shaLines -join "`n") + "`n", $Utf8NoBom)

& gh release create $tagName @uploadPaths $shaFile --title "Zenflix $tagName" --notes $notesText
if ($LASTEXITCODE -ne 0) { throw "gh release create failed." }

Remove-Item -ErrorAction SilentlyContinue $shaFile
Write-Host "Successfully published Zenflix $tagName! Users with the updater installed will automatically detect it."
