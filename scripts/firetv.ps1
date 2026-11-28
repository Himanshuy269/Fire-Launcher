<#
.SYNOPSIS
Windows ADB helper for building, installing, and live-configuring FireLauncher on Fire OS 7 (API 28).
.EXAMPLE
.\scripts\firetv.ps1 -Action build
.\scripts\firetv.ps1 -Action install -Ip 192.168.1.20
.\scripts\firetv.ps1 -Action theme -Ip 192.168.1.20 -Look glass
.\scripts\firetv.ps1 -Action enable-redirect -Ip 192.168.1.20
#>
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("connect", "build", "install", "open", "theme", "enable-redirect", "disable-redirect", "boot-on", "boot-off")]
    [string]$Action,
    [string]$Ip = "",
    [ValidateSet("holo", "glass")]
    [string]$Look = "holo"
)

$ErrorActionPreference = "Stop"
$Pkg = "com.example.firelauncher"
$Activity = "$Pkg/.MainActivity"
$Service = "$Pkg/$Pkg.core.service.HomeRedirectAccessibilityService"
$ApkPath = "app\build\outputs\apk\debug\app-debug.apk"

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $localAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $localAdb) { return $localAdb }
    throw "adb.exe not found in PATH or $localAdb"
}

function Get-TargetSerial {
    if ($Ip) { return "${Ip}:5555" }
    if (Test-Path ".tv-ip") {
        $saved = (Get-Content ".tv-ip" -Raw).Trim()
        if ($saved) { return "${saved}:5555" }
    }
    throw "Provide -Ip <fire-tv-ip> or run connect first."
}

switch ($Action) {
    "build" {
        .\gradlew.bat assembleDebug
        Write-Host "APK ready: $ApkPath"
    }
    "connect" {
        if (-not $Ip) { throw "Provide -Ip <fire-tv-ip>" }
        $adb = Resolve-Adb
        $Ip | Set-Content ".tv-ip" -NoNewline
        & $adb connect "${Ip}:5555"
        & $adb devices -l
    }
    "install" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        .\gradlew.bat assembleDebug
        & $adb -s $serial install -r $ApkPath
        & $adb -s $serial shell am start -n $Activity
    }
    "open" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity
    }
    "theme" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity --es look $Look
    }
    "enable-redirect" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        $existing = (& $adb -s $serial shell settings get secure enabled_accessibility_services).Trim()
        if (-not $existing -or $existing -eq "null") {
            $next = $Service
        } elseif ($existing -notlike "*$Service*") {
            $next = "${existing}:${Service}"
        } else {
            $next = $existing
        }
        & $adb -s $serial shell settings put secure enabled_accessibility_services $next
        & $adb -s $serial shell settings put secure accessibility_enabled 1
        & $adb -s $serial shell am start -n $Activity --ez home_redirect true
    }
    "disable-redirect" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity --ez home_redirect false
    }
    "boot-on" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity --ez boot_launch true
    }
    "boot-off" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity --ez boot_launch false
    }
}
