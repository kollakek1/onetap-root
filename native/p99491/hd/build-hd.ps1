param(
    [string]$NdkHome = "",
    [string]$OutFile = ""
)

# Builds vrhd.ko (an ET_REL arm64 kernel module) with the NDK clang compiler only.
# No Linux kernel source/build tree is required because vrhd.c uses no kernel headers.
# Section header normalization for kernel load_module is done in Kotlin (bindHelper)
# at staging time using the target kernel's exact BTF sizeof(struct module) and vermagic.

$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $OutFile) {
    $OutFile = Join-Path $here "..\..\..\app\src\main\assets\p99491\vrhd.ko"
}

if (-not $NdkHome) {
    $NdkHome = $env:ANDROID_NDK_HOME
}
if (-not $NdkHome) {
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
    if (-not $sdk) { throw "Set ANDROID_HOME or pass -NdkHome explicitly" }
    $candidates = Get-ChildItem (Join-Path $sdk "ndk") -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending
    if ($candidates) { $NdkHome = $candidates[0].FullName }
}

$clangCmd = Join-Path $NdkHome "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android26-clang.cmd"
if (-not (Test-Path $clangCmd)) {
    throw "NDK clang not found: $clangCmd (pass -NdkHome)"
}

$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ("vrhd-build-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
try {
    $obj = Join-Path $tmp "vrhd.o"
    & $clangCmd -c -O2 -Wall -Wextra -ffreestanding -fno-builtin -fno-stack-protector `
        -fno-jump-tables -fno-unwind-tables -fno-asynchronous-unwind-tables `
        (Join-Path $here "vrhd.c") -o $obj
    if ($LASTEXITCODE -ne 0) { throw "clang failed with exit code $LASTEXITCODE" }
    $destDir = Split-Path -Parent $OutFile
    New-Item -ItemType Directory -Force -Path $destDir | Out-Null
    Copy-Item $obj $OutFile -Force
    Write-Host "Built vrhd.ko -> $OutFile ($((Get-Item $OutFile).Length) bytes)"
} finally {
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
