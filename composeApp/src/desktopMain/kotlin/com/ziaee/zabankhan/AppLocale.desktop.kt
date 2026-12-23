package com.ziaee.zabankhan

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.LayoutDirection
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.TextDir

@Composable
internal actual fun ProvideAppLocale(code: String, content: @Composable () -> Unit) {
    val locale = if (code == "system") Locale.current else Locale(code)
    val direction = when (Languages.byCode(locale.language)?.direction) {
        TextDir.RTL -> LayoutDirection.Rtl
        TextDir.LTR -> LayoutDirection.Ltr
        null -> LocalLayoutDirection.current
    }
    ProvideResourceLocale(locale, direction, content)
}
