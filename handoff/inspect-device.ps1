# Read-only inspection. Run while parked, after authorizing the USB debugging prompt.
$ErrorActionPreference = 'Stop'
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { throw 'Install Android platform-tools and add adb to PATH.' }
$devices = @(adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\sdevice$" })
if ($devices.Count -ne 1) { throw 'Exactly one authorized ADB device is required.' }
$serial = ($devices[0] -split '\s+')[0]
$folder = Join-Path $PWD ("triber-audit-" + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $folder | Out-Null
function Inspect([string]$name, [string[]]$parts) {
    & adb -s $serial @parts 2>&1 | Out-File -Encoding utf8 (Join-Path $folder $name)
}
Inspect 'build.txt' @('shell','getprop','ro.build.version.release')
Inspect 'sdk.txt' @('shell','getprop','ro.build.version.sdk')
Inspect 'manufacturer.txt' @('shell','getprop','ro.product.manufacturer')
Inspect 'model.txt' @('shell','getprop','ro.product.model')
Inspect 'hardware.txt' @('shell','getprop','ro.hardware')
Inspect 'screen-size.txt' @('shell','wm','size')
Inspect 'screen-density.txt' @('shell','wm','density')
Inspect 'memory.txt' @('shell','cat','/proc/meminfo')
Inspect 'packages-all.txt' @('shell','pm','list','packages','-f')
Inspect 'packages-user.txt' @('shell','pm','list','packages','-3')
Inspect 'packages-disabled.txt' @('shell','pm','list','packages','-d')
Inspect 'home-resolution.txt' @('shell','cmd','package','resolve-activity','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.HOME')
Inspect 'storage.txt' @('shell','df','-h')
Write-Host "Read-only audit saved to $folder. Review it before sharing."
