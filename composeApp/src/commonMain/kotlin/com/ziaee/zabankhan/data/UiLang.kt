package com.ziaee.zabankhan.data

import com.ziaee.zabankhan.lang.Languages

internal val appLanguages = listOf(Languages.PERSIAN, Languages.ENGLISH, Languages.FRENCH)

internal fun parseUiLang(value: String?): String =
    appLanguages.firstOrNull { it.code == value }?.code ?: "system"
