# Offline build from two local Git checkouts and a pinned upstream AAR.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$UpstreamAar,
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$Python = "python",
    [ValidateRange(1,32)][int]$Jobs = 4
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/..").Path
$base = "$root/.android/073/native"
$aar = (Resolve-Path -LiteralPath $UpstreamAar).Path
if ((Get-FileHash -LiteralPath $aar).Hash -ne 'bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a') {
    throw 'Unexpected upstream AAR'
}
$tools = (Resolve-Path "$Sdk/cmake/3.22.1/bin").Path.Replace('\','/')
$ndk = (Resolve-Path "$Sdk/ndk/27.2.12479018").Path.Replace('\','/')
$wrapper = '15c534717b1cb58261b58d4e4c1200c7f81f668c'
$png = 'cd952f49f95bb27154ae77dbb103032d95f6e580'
$work = New-Item -ItemType Directory -Path "$base/rebuild-$([guid]::NewGuid().ToString('N').Substring(0,8))"
Write-Host "Working directory: $work"
Push-Location $work.FullName
try {
    git -C "$base/wrapper" archive --format=tar --output=../$($work.Name)/src.tar "${wrapper}:tesseract4android/src/main/cpp" libjpeg leptonica tesseract CMakeLists.txt libpng/CMakeLists.txt
    if ($LASTEXITCODE) { throw 'Missing Tesseract4Android source' }
    git -C "$base/png" archive --format=tar --output=../$($work.Name)/png.tar $png
    if ($LASTEXITCODE) { throw 'Missing libpng source' }
    New-Item -ItemType Directory src | Out-Null
    tar -xf src.tar -C src
    if ($LASTEXITCODE) { throw 'Cannot extract Tesseract4Android' }
    New-Item -ItemType Directory src/libpng/src | Out-Null
    tar -xf png.tar -C src/libpng/src
    if ($LASTEXITCODE) { throw 'Cannot extract libpng' }
    Copy-Item src/libpng/src/scripts/pnglibconf.h.prebuilt src/libpng/src/pnglibconf.h
    foreach ($abi in 'arm64-v8a','armeabi-v7a','x86_64','x86') {
        & "$tools/cmake.exe" -S src -B "build/$abi" -G Ninja `
            "-DCMAKE_MAKE_PROGRAM=$tools/ninja.exe" "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" `
            "-DANDROID_ABI=$abi" -DANDROID_PLATFORM=android-21 -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON `
            -DCMAKE_BUILD_TYPE=Release -DCMAKE_EXPORT_COMPILE_COMMANDS=ON
        if ($LASTEXITCODE) { throw "Configure failed for $abi" }
        & "$tools/cmake.exe" --build "build/$abi" --parallel $Jobs
        if ($LASTEXITCODE) { throw "Build failed for $abi" }
    }
    & $Python "$root/scripts/ci/pack_ocr.py" $aar build `
        "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" tesseract4android-4.9.0-png1.6.59.aar
    if ($LASTEXITCODE) { throw 'Packaging failed' }
} finally {
    Pop-Location
}
