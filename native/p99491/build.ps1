# Build VivoRoot's 99491 native payload from MIT C sources.
# Usage: powershell -ExecutionPolicy Bypass -File build.ps1 [-Ndk <path>] [-Out <file>]
param(
    [string]$Ndk = "$env:ANDROID_HOME\ndk\28.2.13676358",
    [string]$Out = ""
)
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $Out) { $Out = Join-Path $here "build\wacom99491" }
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $Out) | Out-Null
$cc = Join-Path $Ndk "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android26-clang.cmd"
if (-not (Test-Path $cc)) {
    # Linux / macOS host layout
    $cc = Join-Path $Ndk "toolchains\llvm\prebuilt\linux-x86_64\bin\aarch64-linux-android26-clang"
}
$sources = @(
    "main.c", "util.c", "uaf.c", "trace.c", "cred.c",
    "stage.c", "vr.c", "selinux.c", "gate.c", "prof.c"
)
$args = @(
    "-O2", "-std=gnu11", "-static", "-fno-stack-protector", "-fno-pic",
    "-I$here", "-Wall", "-Wextra", "-Wno-unused-parameter",
    "-ffile-prefix-map=$here=.", "-fmacro-prefix-map=$here=.",
    "-Wl,--gc-sections", "-Wl,-s", "-Wl,--build-id=none", "-Wl,-z,norelro"
) + ($sources | ForEach-Object { Join-Path $here $_ }) + @("-o", $Out)

Push-Location $here
try {
    & $cc @args
    if ($LASTEXITCODE -ne 0) { throw "clang failed with rc=$LASTEXITCODE" }
} finally {
    Pop-Location
}
$hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $Out).Hash.ToLowerInvariant()
$size = (Get-Item -LiteralPath $Out).Length
Write-Host "Built $Out ($size bytes) sha256=$hash"
