package com.ziaee.zabankhan

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.LayoutDirection

@Composable
internal actual fun ProvideAppLocale(code: String, content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = if (code == "system") configuration.locales[0] else java.util.Locale.forLanguageTag(code)
    val localized = remember(configuration, locale) {
        if (configuration.locales[0] == locale) configuration
        else Configuration(configuration).apply { setLocale(locale) }
    }
    val localizedResources = remember(context, configuration, localized, resources) {
        if (localized === configuration) resources
        else context.createConfigurationContext(localized).resources
    }
    val direction = if (localized.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }

    CompositionLocalProvider(LocalConfiguration provides localized, LocalResources provides localizedResources) {
        ProvideResourceLocale(Locale(locale.toLanguageTag()), direction, content)
    }
}
