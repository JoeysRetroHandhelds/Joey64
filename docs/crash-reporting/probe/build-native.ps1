# Run from the repository root before the probe Gradle build.
$ErrorActionPreference = 'Stop'
$bin = Join-Path $env:ANDROID_HOME 'ndk/27.3.13750724/toolchains/llvm/prebuilt/windows-x86_64/bin'
$root = Join-Path (Get-Location) 'build/offline-probe'
$libs = Join-Path $root 'jni/arm64-v8a'
$assets = Join-Path $root 'assets'
New-Item -ItemType Directory -Force -Path $libs,$assets | Out-Null
$lib = Join-Path $libs 'libofflineprobe.so'
& "$bin/clang.exe" --target=aarch64-linux-android29 -shared -fPIC -g -O0 -fno-omit-frame-pointer '-Wl,--build-id=sha1' '-Wl,-soname,libofflineprobe.so' (Join-Path $PSScriptRoot 'native_probe.c') -o $lib
if ($LASTEXITCODE) { throw "Native probe compilation failed" }
$notes = & "$bin/llvm-readelf.exe" --notes $lib
if ($LASTEXITCODE -or (($notes -join " ") -notmatch 'Build ID: ([a-f0-9]{40})')) { throw "Missing probe ELF build ID" }
$id = $Matches[1]
Set-Content -Path (Join-Path $assets 'offlineprobe.id') -Value $id -Encoding Ascii
Write-Output "Probe build ID $id"
