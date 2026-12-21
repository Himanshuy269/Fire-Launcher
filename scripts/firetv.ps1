<#
.SYNOPSIS
Windows ADB helper for building, installing, and live-configuring FireLauncher on Android TV, Google TV, and Fire TV (API 26+).
.EXAMPLE
.\scripts\firetv.ps1 -Action build
.\scripts\firetv.ps1 -Action install -Ip 192.168.1.20
.\scripts\firetv.ps1 -Action theme -Ip 192.168.1.20 -Look glass
.\scripts\firetv.ps1 -Action set-default-home -Ip 192.168.1.20
.\scripts\firetv.ps1 -Action enable-redirect -Ip 192.168.1.20
.\scripts\firetv.ps1 -Action grant-overlay -Ip 192.168.1.20
.\scripts\firetv.ps1 -Action enable-accessibility -Ip 192.168.1.20
#>
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("connect", "build", "install", "open", "theme", "set-default-home", "enable-redirect", "disable-redirect", "enable-accessibility", "enable-notifications", "grant-overlay", "revoke-overlay", "remote-on", "remote-off", "boot-on", "boot-off")]
    [string]$Action,
    [string]$Ip = "",
    [int]$Port = 5555,
    [ValidateSet("holo", "glass")]
    [string]$Look = "holo",
    [ValidateSet("release", "debug")]
    [string]$Variant = "release"
)

$ErrorActionPreference = "Stop"
$Pkg = "com.example.firelauncher"
$Activity = "$Pkg/.MainActivity"
$Service = "$Pkg/$Pkg.core.service.HomeRedirectAccessibilityService"
$NotifListener = "$Pkg/$Pkg.core.service.LauncherNotificationListenerService"
$ApkPath = if ($Variant -eq "debug") { "app\build\outputs\apk\debug\app-debug.apk" } else { "app\build\outputs\apk\release\app-release.apk" }
$GradleTask = if ($Variant -eq "debug") { "assembleDebug" } else { "assembleRelease" }

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $localAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $localAdb) { return $localAdb }
    throw "adb.exe not found in PATH or $localAdb"
}

function Format-AdbTarget {
    param([string]$Address, [int]$DefaultPort)
    $trimmed = $Address.Trim()
    if ($trimmed -match ':\d+$') { return $trimmed }
    return "${trimmed}:${DefaultPort}"
}

function Get-TargetSerial {
    if ($Ip) { return Format-AdbTarget -Address $Ip -DefaultPort $Port }
    if (Test-Path ".tv-ip") {
        $saved = (Get-Content ".tv-ip" -Raw).Trim()
        if ($saved) { return Format-AdbTarget -Address $saved -DefaultPort $Port }
    }
    throw "Provide -Ip <tv-ip> or run connect first."
}

function Enable-AccessibilityService {
    param([string]$Adb, [string]$Serial)
    $existing = (& $Adb -s $Serial shell settings get secure enabled_accessibility_services).Trim()
    if (-not $existing -or $existing -eq "null") {
        $next = $Service
    } elseif ($existing -notlike "*$Service*") {
        $next = "${existing}:${Service}"
    } else {
        $next = $existing
    }
    & $Adb -s $Serial shell settings put secure enabled_accessibility_services $next
    & $Adb -s $Serial shell settings put secure accessibility_enabled 1
}

switch ($Action) {
    "build" {
        .\gradlew.bat $GradleTask
        Write-Host "APK ready: $ApkPath"
    }
    "connect" {
        if (-not $Ip) { throw "Provide -Ip <tv-ip>" }
        $adb = Resolve-Adb
        $target = Format-AdbTarget -Address $Ip -DefaultPort $Port
        $target | Set-Content ".tv-ip" -NoNewline
        & $adb connect $target
        & $adb devices -l
    }
    "install" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        .\gradlew.bat $GradleTask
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
    "set-default-home" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell cmd package set-home-activity $Activity
        & $adb -s $serial shell am start -n $Activity
    }
    "enable-redirect" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        Enable-AccessibilityService -Adb $adb -Serial $serial
        & $adb -s $serial shell am start -n $Activity --ez home_redirect true
    }
    "disable-redirect" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity --ez home_redirect false
    }
    "enable-accessibility" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        Enable-AccessibilityService -Adb $adb -Serial $serial
    }
    "enable-notifications" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell cmd notification allow_listener $NotifListener
    }
    "grant-overlay" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell appops set $Pkg SYSTEM_ALERT_WINDOW allow
        & $adb -s $serial shell am start -n $Activity --ez floating_remote true
    }
    "revoke-overlay" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell appops set $Pkg SYSTEM_ALERT_WINDOW deny
        & $adb -s $serial shell am start -n $Activity
    }
    "remote-on" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity --ez floating_remote true
    }
    "remote-off" {
        $adb = Resolve-Adb
        $serial = Get-TargetSerial
        & $adb -s $serial shell am start -n $Activity --ez floating_remote false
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
