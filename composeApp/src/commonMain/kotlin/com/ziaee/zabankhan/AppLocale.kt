@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.ziaee.zabankhan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.LayoutDirection
import org.jetbrains.compose.resources.ComposeEnvironment
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.LanguageQualifier
import org.jetbrains.compose.resources.LocalComposeEnvironment
import org.jetbrains.compose.resources.RegionQualifier
import org.jetbrains.compose.resources.ResourceEnvironment

@Composable
internal expect fun ProvideAppLocale(code: String, content: @Composable () -> Unit)

// Compose Resources 1.9 has no public locale provider. Updating its environment
// invalidates resource lookups while preserving navigation and screen state.
@OptIn(InternalResourceApi::class)
@Composable
internal fun ProvideResourceLocale(
    locale: Locale,
    direction: LayoutDirection,
    content: @Composable () -> Unit,
) {
    val parent = LocalComposeEnvironment.current
    val localized = remember(parent, locale) {
        object : ComposeEnvironment {
            @Composable
            override fun rememberEnvironment(): ResourceEnvironment {
                val environment = parent.rememberEnvironment()
                return remember(environment, locale) {
                    ResourceEnvironment(
                        LanguageQualifier(locale.language),
                        RegionQualifier(locale.region),
                        environment.theme,
                        environment.density,
                    )
                }
            }
        }
    }
    CompositionLocalProvider(
        LocalComposeEnvironment provides localized,
        LocalLayoutDirection provides direction,
        content = content,
    )
}
