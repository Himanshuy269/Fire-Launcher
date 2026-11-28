package com.example.firelauncher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.data.PreferencesRepository
import com.example.firelauncher.core.data.WallpaperRepository
import com.example.firelauncher.core.network.LocalSyncServer
import com.example.firelauncher.feature.home.HomeScreen
import com.example.firelauncher.feature.home.HomeViewModel
import com.example.firelauncher.ui.theme.FireLauncherTheme

class MainActivity : ComponentActivity() {

    private lateinit var appRepository: AppRepository
    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var wallpaperRepository: WallpaperRepository
    private lateinit var syncServer: LocalSyncServer
    private lateinit var homeViewModel: HomeViewModel

    @OptIn(ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        appRepository = AppRepository(applicationContext)
        preferencesRepository = PreferencesRepository(applicationContext)
        wallpaperRepository = WallpaperRepository(applicationContext)
        syncServer = LocalSyncServer(
            context = applicationContext,
            appRepository = appRepository,
            preferencesRepository = preferencesRepository,
            wallpaperRepository = wallpaperRepository,
        ).also { it.start() }

        val factory = HomeViewModel.Factory(
            appRepository = appRepository,
            preferencesRepository = preferencesRepository,
            wallpaperRepository = wallpaperRepository,
        )
        homeViewModel = ViewModelProvider(this, factory)[HomeViewModel::class.java]

        setContent {
            val syncStatus by syncServer.status.collectAsStateWithLifecycle()
            FireLauncherTheme(isInDarkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RectangleShape,
                ) {
                    HomeScreen(
                        viewModel = homeViewModel,
                        syncStatus = syncStatus,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homeViewModel.navigateHome()
    }

    override fun onDestroy() {
        syncServer.stop()
        appRepository.unregister()
        super.onDestroy()
    }
}
