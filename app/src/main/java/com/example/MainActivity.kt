package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalStrings
import com.example.i18n.StringsEn
import com.example.i18n.StringsFa
import com.example.ui.MainViewModel
import com.example.ui.navigation.SmartSmsNavHost
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.SetupWizardScreen
import com.example.ui.theme.SmartSmsTheme

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val isLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()

            val strings = if (settings.language == AppLanguage.PERSIAN) StringsFa else StringsEn

            CompositionLocalProvider(
                LocalStrings provides strings,
                LocalAppLanguage provides settings.language,
                LocalLayoutDirection provides settings.language.layoutDirection
            ) {
                SmartSmsTheme(
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColor,
                    isPersian = settings.language == AppLanguage.PERSIAN
                ) {
                    when {
                        isLocked && settings.appLockEnabled -> AppLockScreen(viewModel = viewModel)
                        !settings.setupCompleted -> SetupWizardScreen(
                            viewModel = viewModel,
                            currentLanguage = settings.language,
                            currentTheme = settings.themeMode
                        )
                        else -> SmartSmsNavHost(viewModel = viewModel)
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppPaused()
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
        viewModel.refreshActiveSims()
    }
}
