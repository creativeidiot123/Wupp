param([ValidateSet("arm64-v8a", "x86_64")][string]$Abi = "arm64-v8a")

$ErrorActionPreference = "Stop"
$ndk = $env:ANDROID_NDK_HOME
if (-not $ndk) {
    $ndk = (Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\ndk" -Directory |
        Sort-Object Name -Descending | Select-Object -First 1).FullName
}
$bin = Join-Path $ndk "toolchains\llvm\prebuilt\windows-x86_64\bin"
$target = if ($Abi -eq "arm64-v8a") { "aarch64-linux-android" } else { "x86_64-linux-android" }
$key = $target.Replace("-", "_")
$clang = Join-Path $bin "${target}26-clang.cmd"
if (-not (Test-Path -LiteralPath $clang)) { throw "Android NDK compiler unavailable" }

# GNU rustc looks for dlltool.exe by name when linking host build scripts.
$tools = Join-Path $PSScriptRoot "target\host-tools"
New-Item -ItemType Directory -Force -Path $tools | Out-Null
Copy-Item -LiteralPath "$bin\llvm-dlltool.exe" -Destination "$tools\dlltool.exe" -Force
$env:PATH = "$tools;$env:PATH"
Set-Item "env:CC_$key" $clang
Set-Item "env:AR_$key" "$bin\llvm-ar.exe"
Set-Item "env:CARGO_TARGET_$($key.ToUpperInvariant())_LINKER" $clang
$env:CARGO_PROFILE_DEV_DEBUG = "0"
$targetDir = Join-Path $PSScriptRoot "target"
# NDK r27 defaults to 4 KB. Align the final library for both 4 KB and 16 KB devices.
cargo rustc --manifest-path "$PSScriptRoot\Cargo.toml" --lib --locked --target $target --target-dir $targetDir -- `
    -C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-z,common-page-size=16384
if ($LASTEXITCODE -ne 0) { throw "Web adapter build failed" }

$dest = Join-Path $PSScriptRoot "..\next\src\debug\jniLibs\$Abi"
New-Item -ItemType Directory -Force -Path $dest | Out-Null
# Keep the symbol table in Cargo's output for debugging, outside the APK.
& "$bin\llvm-strip.exe" --strip-unneeded -o "$dest\libwupp_web.so" "$targetDir\$target\debug\libwupp_web.so"
if ($LASTEXITCODE -ne 0) { throw "Web adapter packaging failed" }
