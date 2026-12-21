/*
 * Adapted from Unbloat-Your-TV (Lite Home) — HomeActivity.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.data.LauncherPrefs
import com.example.firelauncher.core.data.NotificationRepository
import com.example.firelauncher.core.data.SystemStatusRepository
import com.example.firelauncher.core.data.UpdateRepository
import com.example.firelauncher.core.model.LauncherAction
import com.example.firelauncher.core.model.Tile
import com.example.firelauncher.core.service.FloatingRemoteService
import com.example.firelauncher.core.service.HomeRedirectAccessibilityService
import com.example.firelauncher.feature.apps.AppsPanelController
import com.example.firelauncher.feature.home.GlassUi
import com.example.firelauncher.feature.home.HoloUi
import com.example.firelauncher.feature.home.HomeHost
import com.example.firelauncher.feature.home.HomeUi
import com.example.firelauncher.feature.menu.ContextMenuController
import com.example.firelauncher.feature.notifications.NotificationsPanelController

class MainActivity : Activity(), HomeHost {
    override val activity: Activity get() = this
    override var favs: List<Tile> = emptyList(); private set
    override var ps5: Tile? = null; private set

    private lateinit var ui: HomeUi
    private lateinit var themeRoot: FrameLayout
    private lateinit var appsController: AppsPanelController
    private lateinit var notificationsController: NotificationsPanelController
    private lateinit var menuController: ContextMenuController
    private val colours = HashMap<String, Int>()
    private val look get() = LauncherPrefs.getLook(this)
    private var awaitingOverlayPermission = false
    private var awaitingInstallPermission = false
    private var awaitingHomeSettings = false
    private var pendingUpdateRelease: UpdateRepository.ReleaseInfo? = null
    private var updateMenuToken = 0
    private var lastDownloadPct = 0
    private var backCallback: OnBackInvokedCallback? = null

    private val notificationListener: () -> Unit = {
        runOnUiThread {
            ui.updateNotificationBadge(NotificationRepository.count)
            notificationsController.refreshIfOpen()
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.data?.schemeSpecificPart == packageName) return
            colours.clear()
            HomeRedirectAccessibilityService.refreshDetectedHomePackages()
            refresh(-1)
            if (appsController.isOpen) appsController.show(appsController.picking, favs)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        themeRoot = findViewById(R.id.theme_root)
        menuController = ContextMenuController(
            activity = this,
            menuLayer = findViewById(R.id.menu_layer),
            menuCard = findViewById(R.id.menu_card),
            menuTitle = findViewById(R.id.menu_title),
        )
        appsController = AppsPanelController(
            activity = this,
            themeRoot = themeRoot,
            appsPanel = findViewById(R.id.apps_panel),
            appsTitle = findViewById(R.id.apps_title),
            appsSubtitle = findViewById(R.id.apps_subtitle),
            appsGrid = findViewById(R.id.apps_grid),
            onOpenTile = ::open,
            onAddFavourite = ::addFavourite,
            onAppMenu = ::appMenu,
            onUiStop = { ui.stop() },
            onUiStartAndFocus = {
                ui.start()
                ui.focusHome()
            },
        )
        notificationsController = NotificationsPanelController(
            activity = this,
            themeRoot = themeRoot,
            panel = findViewById(R.id.notifications_panel),
            subtitle = findViewById(R.id.notifications_subtitle),
            accessBtn = findViewById(R.id.btn_notifications_access),
            clearBtn = findViewById(R.id.btn_notifications_clear),
            closeBtn = findViewById(R.id.btn_notifications_close),
            listContainer = findViewById(R.id.notifications_list),
            onUiStop = { ui.stop() },
            onUiStartAndFocus = {
                ui.start()
                ui.focusHome()
            },
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            OnBackInvokedCallback { handleBackPress() }.also { cb ->
                backCallback = cb
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    cb,
                )
            }
        }

        applyLiveConfigExtras(intent)
        ui = if (look == LauncherPrefs.LOOK_GLASS) GlassUi(this, themeRoot) else HoloUi(this, themeRoot)
        window.setBackgroundDrawable(null)
        registerPackageUpdates()
        refresh(0)
        ensureWifiSsidPermissionIfNeeded()
    }

    private fun ensureWifiSsidPermissionIfNeeded() {
        val status = SystemStatusRepository.wifiStatus(this)
        if (!status.connected || status.name != "Wi-Fi") return
        if (LauncherPrefs.wasLocationPermissionAsked(this)) return
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (checkSelfPermission(required[0]) != PackageManager.PERMISSION_GRANTED) {
            LauncherPrefs.markLocationPermissionAsked(this)
            requestPermissions(required, REQ_WIFI_LOCATION)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_WIFI_LOCATION) {
            ui.refreshStatus()
        }
    }

    override fun onStart() {
        super.onStart()
        NotificationRepository.addListener(notificationListener)
        NotificationRepository.refresh()
        ui.updateNotificationBadge(NotificationRepository.count)
        if (!appsController.isOpen && !notificationsController.isOpen) ui.start()
    }

    override fun onResume() {
        super.onResume()
        HomeRedirectAccessibilityService.setLauncherVisible(true)
        FloatingRemoteService.syncState(this)
        NotificationRepository.refresh()
        ui.updateNotificationBadge(NotificationRepository.count)
        notificationsController.refreshIfOpen()
        if (awaitingOverlayPermission) {
            awaitingOverlayPermission = false
            if (FloatingRemoteService.canDrawOverlays(this) && LauncherPrefs.isFloatingRemoteEnabled(this)) {
                Toast.makeText(this, R.string.floating_remote_enabled_toast, Toast.LENGTH_SHORT).show()
            }
        }
        if (awaitingInstallPermission) {
            awaitingInstallPermission = false
            val pending = pendingUpdateRelease
            pendingUpdateRelease = null
            if (pending != null && UpdateRepository.canInstallUpdates(this)) {
                startUpdateDownloadAndInstall(pending)
            }
        }
        if (awaitingHomeSettings) {
            awaitingHomeSettings = false
            if (AppRepository.isDefaultHomeApp(this)) {
                Toast.makeText(this, R.string.default_home_active_toast, Toast.LENGTH_SHORT).show()
            }
        }
        ui.resume()
    }

    override fun onPause() {
        HomeRedirectAccessibilityService.setLauncherVisible(false)
        super.onPause()
    }

    override fun onStop() {
        NotificationRepository.removeListener(notificationListener)
        ui.stop()
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            colours.clear()
        }
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            backCallback = null
        }
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        val prevLook = look
        applyLiveConfigExtras(intent)
        if (look != prevLook) {
            swapUi()
            return
        }
        if (menuController.isOpen) menuController.close()
        if (appsController.isOpen) appsController.hide()
        if (notificationsController.isOpen) notificationsController.hide()
        ui.focusHome()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) ui.poke()
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!menuController.isOpen &&
            !appsController.isOpen &&
            !notificationsController.isOpen
        ) {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    val anchor = when (val active = ui) {
                        is HoloUi -> active.menuAnchor()
                        is GlassUi -> active.menuAnchor()
                        else -> themeRoot
                    }
                    moreMenu(anchor)
                    return true
                }
                KeyEvent.KEYCODE_ALL_APPS -> {
                    appsController.show(pick = false, favourites = favs)
                    return true
                }
                KeyEvent.KEYCODE_SETTINGS -> {
                    AppRepository.openSystemSettings(this)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    @SuppressLint("GestureBackNavigation")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleBackPress()
    }

    private fun handleBackPress() {
        when {
            menuController.isOpen -> menuController.close()
            appsController.isOpen -> appsController.hide()
            notificationsController.isOpen -> notificationsController.hide()
        }
    }

    override fun onSearchRequested(): Boolean {
        return runCatching {
            startSearch(null, false, null, true)
            true
        }.getOrDefault(false)
    }

    private fun registerPackageUpdates() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(packageReceiver, filter, RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(packageReceiver, filter)
        }
    }

    private fun applyLiveConfigExtras(intent: Intent?) {
        intent?.getStringExtra("look")?.let { LauncherPrefs.setLook(this, it) }
        if (intent?.hasExtra("home_redirect") == true) {
            LauncherPrefs.setHomeRedirectEnabled(this, intent.getBooleanExtra("home_redirect", false))
        }
        if (intent?.hasExtra("boot_launch") == true) {
            LauncherPrefs.setLaunchOnBootEnabled(this, intent.getBooleanExtra("boot_launch", false))
        }
        if (intent?.hasExtra("floating_remote") == true) {
            LauncherPrefs.setFloatingRemoteEnabled(this, intent.getBooleanExtra("floating_remote", false))
        }
    }

    private fun refresh(focus: Int) {
        favs = AppRepository.favourites(this)
        ps5 = AppRepository.input(this, AppRepository.PS5)
        ui.render(focus)
    }

    private fun swapUi() {
        ui.stop()
        themeRoot.removeAllViews()
        colours.clear()
        ui = if (look == LauncherPrefs.LOOK_GLASS) GlassUi(this, themeRoot) else HoloUi(this, themeRoot)
        refresh(0)
        ui.updateNotificationBadge(NotificationRepository.count)
        ui.start()
        ui.resume()
    }

    override fun colour(t: Tile): Int = colours.getOrPut(t.id) { AppRepository.vivid(this, t) }

    override fun addTile(): Tile = Tile(
        id = ADD,
        label = getString(R.string.add),
        subtitle = getString(R.string.add_hint),
        art = getDrawable(R.drawable.ic_add)!!,
        crop = false,
    )

    override fun open(t: Tile) {
        if (t.id == ADD) appsController.show(pick = true, favourites = favs) else AppRepository.open(this, t.id)
    }

    override fun openPs5() {
        ps5?.let(::open) ?: Toast.makeText(this, R.string.ps5_missing, Toast.LENGTH_SHORT).show()
    }

    override fun moreMenu(anchor: View) {
        val notifCount = NotificationRepository.count
        val notifLabel = if (notifCount > 0) {
            getString(R.string.notifications_count, notifCount)
        } else {
            getString(R.string.notifications)
        }
        menuController.show(
            anchor = anchor,
            heading = getString(R.string.menu),
            actions = listOf(
                LauncherAction(R.drawable.ic_grid, getString(R.string.all_apps)) {
                    appsController.show(pick = false, favourites = favs)
                },
                LauncherAction(R.drawable.ic_notifications, notifLabel) {
                    notificationsController.show()
                },
                LauncherAction(R.drawable.ic_settings, getString(R.string.settings)) {
                    AppRepository.openSystemSettings(this)
                },
                LauncherAction(
                    R.drawable.ic_palette,
                    getString(if (look == LauncherPrefs.LOOK_GLASS) R.string.theme_holo else R.string.theme_glass),
                ) {
                    val next = if (look == LauncherPrefs.LOOK_GLASS) LauncherPrefs.LOOK_HOLO else LauncherPrefs.LOOK_GLASS
                    LauncherPrefs.setLook(this, next)
                    menuController.close()
                    swapUi()
                },
                LauncherAction(R.drawable.ic_pin, getString(R.string.launcher_settings)) {
                    launcherSettingsMenu(anchor)
                },
                LauncherAction(R.drawable.ic_update, getString(R.string.check_updates)) {
                    checkForUpdatesMenu(anchor)
                },
            ),
        )
    }

    private fun checkForUpdatesMenu(anchor: View) {
        val current = UpdateRepository.currentVersion(this)
        val token = ++updateMenuToken
        val heading = getString(R.string.update_heading, current.name)

        if (UpdateRepository.isDownloading()) {
            menuController.show(
                anchor = anchor,
                heading = heading,
                actions = listOf(
                    LauncherAction(R.drawable.ic_update, getString(R.string.update_downloading, lastDownloadPct)) {},
                ),
            )
            return
        }

        menuController.show(
            anchor = anchor,
            heading = heading,
            actions = listOf(
                LauncherAction(R.drawable.ic_update, getString(R.string.update_checking)) {},
            ),
        )

        UpdateRepository.checkForUpdateAsync(this) { result ->
            if (isDestroyed || isFinishing || !menuController.isOpen || token != updateMenuToken) {
                return@checkForUpdateAsync
            }
            showUpdateResultMenu(anchor, result)
        }
    }

    private fun showUpdateResultMenu(anchor: View, result: UpdateRepository.CheckResult) {
        val canInstall = UpdateRepository.canInstallUpdates(this)
        val currentName = when (result) {
            is UpdateRepository.CheckResult.UpdateAvailable -> result.current.name
            is UpdateRepository.CheckResult.UpToDate -> result.current.name
            is UpdateRepository.CheckResult.NoReleases -> result.current.name
            is UpdateRepository.CheckResult.Error -> result.current.name
        }
        val heading = getString(R.string.update_heading, currentName)

        val primaryAction = when (result) {
            is UpdateRepository.CheckResult.UpdateAvailable -> LauncherAction(
                R.drawable.ic_update,
                getString(R.string.update_available_install, result.release.displayVersion),
            ) {
                startUpdateDownloadAndInstall(result.release)
            }
            is UpdateRepository.CheckResult.UpToDate -> LauncherAction(
                R.drawable.ic_update,
                getString(R.string.update_up_to_date, result.latestTag),
            ) {
                checkForUpdatesMenu(anchor)
            }
            is UpdateRepository.CheckResult.NoReleases -> LauncherAction(
                R.drawable.ic_update,
                getString(R.string.update_no_release),
            ) {
                checkForUpdatesMenu(anchor)
            }
            is UpdateRepository.CheckResult.Error -> LauncherAction(
                R.drawable.ic_update,
                getString(R.string.update_check_failed),
            ) {
                checkForUpdatesMenu(anchor)
            }
        }

        val permissionAction = LauncherAction(
            R.drawable.ic_settings,
            getString(if (canInstall) R.string.update_unknown_apps_granted else R.string.update_allow_unknown_apps),
        ) {
            if (canInstall) {
                showUpdateResultMenu(anchor, result)
            } else {
                awaitingInstallPermission = true
                pendingUpdateRelease = (result as? UpdateRepository.CheckResult.UpdateAvailable)?.release
                UpdateRepository.openInstallPermissionSettings(this)
                Toast.makeText(this, R.string.update_unknown_apps_toast, Toast.LENGTH_LONG).show()
            }
        }

        val recheckAction = if (result is UpdateRepository.CheckResult.UpdateAvailable) {
            LauncherAction(R.drawable.ic_right, getString(R.string.check_updates)) {
                checkForUpdatesMenu(anchor)
            }
        } else {
            null
        }

        menuController.show(
            anchor = anchor,
            heading = heading,
            actions = listOfNotNull(primaryAction, permissionAction, recheckAction),
        )
    }

    private fun startUpdateDownloadAndInstall(release: UpdateRepository.ReleaseInfo) {
        if (!UpdateRepository.canInstallUpdates(this)) {
            awaitingInstallPermission = true
            pendingUpdateRelease = release
            UpdateRepository.openInstallPermissionSettings(this)
            Toast.makeText(this, R.string.update_unknown_apps_toast, Toast.LENGTH_LONG).show()
            return
        }
        lastDownloadPct = 0
        Toast.makeText(this, R.string.update_downloading_started, Toast.LENGTH_SHORT).show()
        UpdateRepository.downloadAndInstallAsync(
            ctx = this,
            release = release,
            onProgress = { pct -> lastDownloadPct = pct },
            onComplete = { outcome ->
                when (outcome) {
                    UpdateRepository.InstallLaunchResult.LAUNCHED_INSTALLER -> Unit
                    UpdateRepository.InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                        awaitingInstallPermission = true
                        pendingUpdateRelease = release
                        UpdateRepository.openInstallPermissionSettings(this)
                        Toast.makeText(this, R.string.update_unknown_apps_toast, Toast.LENGTH_LONG).show()
                    }
                    UpdateRepository.InstallLaunchResult.DOWNLOAD_FAILED -> {
                        Toast.makeText(this, R.string.update_download_failed, Toast.LENGTH_SHORT).show()
                    }
                    UpdateRepository.InstallLaunchResult.INSTALLER_NOT_FOUND -> {
                        Toast.makeText(this, R.string.update_installer_unavailable, Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }

    private fun launcherSettingsMenu(anchor: View, focusIndex: Int = 0) {
        val isDefaultHome = AppRepository.isDefaultHomeApp(this)
        val canOpenHome = AppRepository.canOpenHomeSettings(this)
        val serviceActive = HomeRedirectAccessibilityService.isServiceEnabled(this)
        val redirectEnabled = LauncherPrefs.isHomeRedirectEnabled(this)
        val bootEnabled = LauncherPrefs.isLaunchOnBootEnabled(this)
        val floatingEnabled = LauncherPrefs.isFloatingRemoteEnabled(this)
        val overlayGranted = FloatingRemoteService.canDrawOverlays(this)
        val startupActive = isDefaultHome || bootEnabled || (redirectEnabled && serviceActive)

        val statusText = getString(if (startupActive) R.string.startup_enabled else R.string.startup_disabled)
        val homeState = getString(if (isDefaultHome) R.string.default_home_active else R.string.default_home_not_set)
        val bootState = getString(if (bootEnabled) R.string.state_on else R.string.state_off)
        val redirectState = getString(if (redirectEnabled) R.string.state_on else R.string.state_off)
        val floatingState = getString(if (floatingEnabled) R.string.state_on else R.string.state_off)
        val overlayState = getString(if (overlayGranted) R.string.permission_granted else R.string.permission_required)
        val serviceState = getString(if (serviceActive) R.string.service_active else R.string.service_inactive)
        val clock24h = LauncherPrefs.is24HourClock(this)
        val weatherEnabled = LauncherPrefs.isWeatherEnabled(this)
        val aqiEnabled = LauncherPrefs.isAqiEnabled(this)
        val clockLabel = getString(if (clock24h) R.string.clock_24h_label else R.string.clock_12h_label)
        val weatherState = getString(if (weatherEnabled) R.string.state_on else R.string.state_off)
        val aqiState = getString(if (aqiEnabled) R.string.state_on else R.string.state_off)
        val hiddenCount = LauncherPrefs.getHiddenApps(this).size

        val actions = ArrayList<LauncherAction>(10)
        fun addAction(icon: Int, label: String, onRun: (Int) -> Unit) {
            val idx = actions.size
            actions.add(LauncherAction(icon, label) { onRun(idx) })
        }

        if (isDefaultHome || canOpenHome) {
            addAction(R.drawable.ic_remote_home, getString(R.string.default_home_status, homeState)) { idx ->
                if (canOpenHome) {
                    awaitingHomeSettings = true
                    if (!AppRepository.openHomeSettings(this)) {
                        awaitingHomeSettings = false
                        Toast.makeText(this, R.string.default_home_unavailable_toast, Toast.LENGTH_LONG).show()
                        launcherSettingsMenu(anchor, focusIndex = idx)
                    }
                } else {
                    Toast.makeText(this, R.string.default_home_active_toast, Toast.LENGTH_SHORT).show()
                    launcherSettingsMenu(anchor, focusIndex = idx)
                }
            }
        }

        addAction(R.drawable.ic_right, getString(R.string.boot_launch_status, bootState)) { idx ->
            val next = !bootEnabled
            LauncherPrefs.setLaunchOnBootEnabled(this, next)
            Toast.makeText(
                this,
                if (next) R.string.boot_launch_enabled_toast else R.string.boot_launch_disabled_toast,
                Toast.LENGTH_SHORT,
            ).show()
            launcherSettingsMenu(anchor, focusIndex = idx)
        }
        addAction(R.drawable.ic_pin, getString(R.string.home_redirect_status, redirectState)) { idx ->
            val next = !redirectEnabled
            LauncherPrefs.setHomeRedirectEnabled(this, next)
            val toastRes = when {
                next && !serviceActive -> R.string.home_redirect_needs_service_toast
                next -> R.string.home_redirect_enabled_toast
                else -> R.string.home_redirect_disabled_toast
            }
            Toast.makeText(
                this,
                toastRes,
                if (next && !serviceActive) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
            ).show()
            launcherSettingsMenu(anchor, focusIndex = idx)
        }
        addAction(R.drawable.ic_right, getString(R.string.floating_remote_status, floatingState)) { idx ->
            val next = !floatingEnabled
            LauncherPrefs.setFloatingRemoteEnabled(this, next)
            FloatingRemoteService.syncState(this)
            if (next && !overlayGranted) {
                requestOverlayPermission()
            } else {
                Toast.makeText(
                    this,
                    if (next) R.string.floating_remote_enabled_toast else R.string.floating_remote_disabled_toast,
                    Toast.LENGTH_SHORT,
                ).show()
                launcherSettingsMenu(anchor, focusIndex = idx)
            }
        }
        addAction(R.drawable.ic_info, getString(R.string.overlay_permission_status, overlayState)) { idx ->
            if (overlayGranted) {
                FloatingRemoteService.syncState(this)
                Toast.makeText(this, R.string.overlay_permission_already_granted_toast, Toast.LENGTH_SHORT).show()
                launcherSettingsMenu(anchor, focusIndex = idx)
            } else {
                requestOverlayPermission()
            }
        }
        addAction(R.drawable.ic_settings, getString(R.string.accessibility_settings_btn, serviceState)) {
            AppRepository.openAccessibilitySettings(this)
        }
        addAction(R.drawable.ic_info, getString(R.string.clock_format_status, clockLabel)) { idx ->
            LauncherPrefs.set24HourClock(this, !clock24h)
            ui.refreshStatus()
            launcherSettingsMenu(anchor, focusIndex = idx)
        }
        addAction(R.drawable.ic_palette, getString(R.string.weather_status, weatherState)) { idx ->
            LauncherPrefs.setWeatherEnabled(this, !weatherEnabled)
            ui.refreshStatus()
            launcherSettingsMenu(anchor, focusIndex = idx)
        }
        addAction(R.drawable.ic_info, getString(R.string.aqi_status, aqiState)) { idx ->
            LauncherPrefs.setAqiEnabled(this, !aqiEnabled)
            ui.refreshStatus()
            launcherSettingsMenu(anchor, focusIndex = idx)
        }
        if (hiddenCount > 0) {
            addAction(R.drawable.ic_add, getString(R.string.restore_hidden_apps, hiddenCount)) {
                LauncherPrefs.clearHiddenApps(this)
                Toast.makeText(this, R.string.hidden_apps_restored_toast, Toast.LENGTH_SHORT).show()
                launcherSettingsMenu(anchor, focusIndex = 0)
            }
        }

        menuController.show(
            anchor = anchor,
            heading = getString(R.string.launcher_settings_heading, statusText),
            focusIndex = focusIndex,
            actions = actions,
        )
    }

    private fun requestOverlayPermission() {
        when (FloatingRemoteService.openOverlayPermissionSettings(this)) {
            FloatingRemoteService.OverlaySettingsResult.OPENED_OVERLAY_SETTINGS -> {
                awaitingOverlayPermission = true
                Toast.makeText(this, R.string.floating_remote_needs_overlay_toast, Toast.LENGTH_LONG).show()
            }
            FloatingRemoteService.OverlaySettingsResult.OPENED_FALLBACK_SETTINGS -> {
                awaitingOverlayPermission = true
                Toast.makeText(this, R.string.overlay_permission_fireos_fallback_toast, Toast.LENGTH_LONG).show()
            }
            FloatingRemoteService.OverlaySettingsResult.FAILED -> {
                Toast.makeText(this, R.string.overlay_permission_fireos_fallback_toast, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun favouriteMenu(anchor: View, index: Int, restore: View) {
        val ids = favs.map { it.id }.toMutableList()
        fun save(focus: Int) {
            AppRepository.saveFavourites(this, ids)
            refresh(focus)
        }
        menuController.show(
            anchor = anchor,
            heading = favs[index].label,
            actions = listOfNotNull(
                LauncherAction(R.drawable.ic_left, getString(R.string.move_left)) {
                    ids.add(index - 1, ids.removeAt(index))
                    save(index - 1)
                }.takeIf { index > 0 },
                LauncherAction(R.drawable.ic_right, getString(R.string.move_right)) {
                    ids.add(index + 1, ids.removeAt(index))
                    save(index + 1)
                }.takeIf { index < ids.lastIndex },
                LauncherAction(R.drawable.ic_remove, getString(R.string.remove_from_home)) {
                    ids.removeAt(index)
                    save(index)
                },
                appInfo(favs[index]),
            ),
            restore = restore,
        )
    }

    private fun appInfo(t: Tile) = LauncherAction(R.drawable.ic_info, getString(R.string.app_info)) {
        AppRepository.start(
            this,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", t.id, null)),
        )
    }.takeIf { !t.id.startsWith("input:") }

    private fun addFavourite(t: Tile) {
        AppRepository.saveFavourites(this, favs.map { it.id } + t.id)
        val at = favs.size
        appsController.hide()
        refresh(at)
    }

    private fun appMenu(anchor: View, t: Tile) {
        val canAdd = favs.size < AppRepository.MAX_FAVS && favs.none { it.id == t.id }
        menuController.show(
            anchor = anchor,
            heading = t.label,
            actions = listOfNotNull(
                LauncherAction(R.drawable.ic_pin, getString(R.string.add_to_home)) { addFavourite(t) }.takeIf { canAdd },
                LauncherAction(R.drawable.ic_remove, getString(R.string.hide_from_all_apps)) {
                    LauncherPrefs.hideApp(this, t.id)
                    Toast.makeText(this, R.string.app_hidden_toast, Toast.LENGTH_SHORT).show()
                    appsController.show(pick = false, favourites = favs)
                }.takeIf { !t.id.startsWith("input:") },
                appInfo(t),
            ),
        )
    }

    companion object {
        const val ADD = "add"
        private const val REQ_WIFI_LOCATION = 1001
    }
}
