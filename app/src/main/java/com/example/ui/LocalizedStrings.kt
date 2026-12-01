package com.example.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection
import com.example.model.AppLanguage
import java.util.Locale

val LocalAppResources = staticCompositionLocalOf<Resources> {
  error("LocalAppResources not provided")
}

@Composable
@ReadOnlyComposable
fun appString(@StringRes id: Int, vararg formatArgs: Any): String {
  val res = LocalAppResources.current
  return if (formatArgs.isEmpty()) res.getString(id) else res.getString(id, *formatArgs)
}

fun resolveLocale(language: AppLanguage, systemResources: Resources): Locale {
  return when (language) {
    AppLanguage.ARABIC -> Locale.forLanguageTag("ar")
    AppLanguage.ENGLISH -> Locale.forLanguageTag("en")
    AppLanguage.SYSTEM -> {
      val locales = systemResources.configuration.locales
      if (!locales.isEmpty) locales[0] else Locale.getDefault()
    }
  }
}

fun createLocalizedResources(context: Context, locale: Locale): Resources {
  val config = Configuration(context.resources.configuration).apply {
    setLocale(locale)
    setLayoutDirection(locale)
  }
  return context.createConfigurationContext(config).resources
}

fun isRtlLocale(locale: Locale): LayoutDirection {
  return if (locale.language.equals("ar", ignoreCase = true)) {
    LayoutDirection.Rtl
  } else {
    LayoutDirection.Ltr
  }
}
