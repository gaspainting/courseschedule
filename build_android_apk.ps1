$ErrorActionPreference = "Stop"

function Invoke-Checked {
    param(
        [Parameter(Mandatory = $true)]
        [string] $FilePath,
        [Parameter(Mandatory = $true)]
        [string[]] $Arguments
    )
    & $FilePath @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Command failed ($LASTEXITCODE): $FilePath $($Arguments -join ' ')"
    }
}

$ProjectRoot = $PSScriptRoot
$SdkRoot = $env:ANDROID_HOME
if (-not $SdkRoot) {
    $SdkRoot = $env:ANDROID_SDK_ROOT
}
if (-not $SdkRoot) {
    throw "ANDROID_HOME or ANDROID_SDK_ROOT is not set."
}

$PreferredPlatform = Join-Path $SdkRoot "platforms\android-35"
if (Test-Path (Join-Path $PreferredPlatform "android.jar")) {
    $PlatformDir = Get-Item -LiteralPath $PreferredPlatform
} else {
    $PlatformDir = Get-ChildItem -LiteralPath (Join-Path $SdkRoot "platforms") -Directory |
        Where-Object { Test-Path (Join-Path $_.FullName "android.jar") } |
        Sort-Object Name -Descending |
        Select-Object -First 1
}
if (-not $PlatformDir) {
    throw "No Android platform with android.jar found."
}

$PreferredBuildTools = Join-Path $SdkRoot "build-tools\35.0.0"
if ((Test-Path (Join-Path $PreferredBuildTools "aapt2.exe")) -and
    (Test-Path (Join-Path $PreferredBuildTools "d8.bat")) -and
    (Test-Path (Join-Path $PreferredBuildTools "apksigner.bat")) -and
    (Test-Path (Join-Path $PreferredBuildTools "zipalign.exe"))) {
    $BuildToolsDir = Get-Item -LiteralPath $PreferredBuildTools
} else {
    $BuildToolsDir = Get-ChildItem -LiteralPath (Join-Path $SdkRoot "build-tools") -Directory |
        Where-Object {
            (Test-Path (Join-Path $_.FullName "aapt2.exe")) -and
            (Test-Path (Join-Path $_.FullName "d8.bat")) -and
            (Test-Path (Join-Path $_.FullName "apksigner.bat")) -and
            (Test-Path (Join-Path $_.FullName "zipalign.exe"))
        } |
        Sort-Object Name -Descending |
        Select-Object -First 1
}
if (-not $BuildToolsDir) {
    throw "No complete Android build-tools found."
}

$AndroidJar = Join-Path $PlatformDir.FullName "android.jar"
$Aapt2 = Join-Path $BuildToolsDir.FullName "aapt2.exe"
$D8 = Join-Path $BuildToolsDir.FullName "d8.bat"
$ZipAlign = Join-Path $BuildToolsDir.FullName "zipalign.exe"
$ApkSigner = Join-Path $BuildToolsDir.FullName "apksigner.bat"

$BuildDir = Join-Path $ProjectRoot "build"
$GenDir = Join-Path $BuildDir "gen"
$ClassesDir = Join-Path $BuildDir "classes"
$DexDir = Join-Path $BuildDir "dex"
$DistDir = Join-Path $ProjectRoot "dist"
$CompiledRes = Join-Path $BuildDir "compiled.zip"
$UnsignedApk = Join-Path $BuildDir "CourseSchedule-unsigned.apk"
$DexedApk = Join-Path $BuildDir "CourseSchedule-dexed.apk"
$AlignedApk = Join-Path $BuildDir "CourseSchedule-aligned.apk"
$FinalApk = Join-Path $DistDir "CourseSchedule.apk"
$CompatibleApk = Join-Path $DistDir "CourseSchedule-compatible.apk"
$KeyStoreDir = Join-Path $ProjectRoot "keystore"
$KeyStore = Join-Path $KeyStoreDir "course-schedule-debug.keystore"

Remove-Item -Recurse -Force -LiteralPath $BuildDir -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $BuildDir, $GenDir, $ClassesDir, $DexDir, $DistDir, $KeyStoreDir | Out-Null

Invoke-Checked $Aapt2 @("compile", "--dir", (Join-Path $ProjectRoot "res"), "-o", $CompiledRes)
Invoke-Checked $Aapt2 @(
    "link",
    "-o", $UnsignedApk,
    "-I", $AndroidJar,
    "--manifest", (Join-Path $ProjectRoot "AndroidManifest.xml"),
    "-R", $CompiledRes,
    "--java", $GenDir,
    "--auto-add-overlay"
)

$JavaSources = @()
$JavaSources += Get-ChildItem -LiteralPath (Join-Path $ProjectRoot "src\main\java") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$JavaSources += Get-ChildItem -LiteralPath $GenDir -Recurse -Filter *.java | ForEach-Object { $_.FullName }

Invoke-Checked "javac" (@("-encoding", "UTF-8", "-source", "11", "-target", "11", "-classpath", $AndroidJar, "-d", $ClassesDir) + $JavaSources)

$ClassFiles = Get-ChildItem -LiteralPath $ClassesDir -Recurse -Filter *.class | ForEach-Object { $_.FullName }
Invoke-Checked $D8 (@("--lib", $AndroidJar, "--min-api", "23", "--output", $DexDir) + $ClassFiles)

Copy-Item -LiteralPath $UnsignedApk -Destination $DexedApk -Force
Invoke-Checked "jar" @("uf", $DexedApk, "-C", $DexDir, "classes.dex")
Invoke-Checked $ZipAlign @("-f", "-p", "4", $DexedApk, $AlignedApk)

if (-not (Test-Path -LiteralPath $KeyStore)) {
    Invoke-Checked "keytool" @(
        "-genkeypair",
        "-keystore", $KeyStore,
        "-storepass", "courseschedule",
        "-keypass", "courseschedule",
        "-alias", "courseschedule",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "10000",
        "-dname", "CN=CourseSchedule,O=GasPainting,C=CN"
    )
}

Invoke-Checked $ApkSigner @(
    "sign",
    "--ks", $KeyStore,
    "--ks-key-alias", "courseschedule",
    "--ks-pass", "pass:courseschedule",
    "--key-pass", "pass:courseschedule",
    "--out", $FinalApk,
    $AlignedApk
)

Invoke-Checked $ApkSigner @("verify", "--verbose", $FinalApk)
Copy-Item -LiteralPath $FinalApk -Destination $CompatibleApk -Force

Write-Host ""
Write-Host "Done: $FinalApk"
Write-Host "Compatible copy: $CompatibleApk"
Write-Host "Platform: $($PlatformDir.Name)"
Write-Host "Build tools: $($BuildToolsDir.Name)"
