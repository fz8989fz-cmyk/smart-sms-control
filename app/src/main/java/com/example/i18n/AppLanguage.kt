package com.example.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection

enum class AppLanguage(val code: String, val displayName: String, val isRtl: Boolean) {
    ENGLISH("en", "English", false),
    PERSIAN("fa", "فارسی", true);

    val layoutDirection: LayoutDirection
        get() = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
}

val LocalStrings = staticCompositionLocalOf<AppStrings> { StringsEn }
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }
