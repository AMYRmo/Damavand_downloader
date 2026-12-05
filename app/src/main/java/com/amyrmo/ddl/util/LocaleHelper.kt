package com.amyrmo.ddl.util

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import com.amyrmo.ddl.data.SettingsStore
import java.util.Locale

/**
 * In-app language (System / فارسی / English). Applied by wrapping the base
 * context of the Activity and the services, which works on every API level
 * without AppCompat. "system" keeps the phone language.
 */
object LocaleHelper {

    /** The phone's locale before the app overrode the JVM default. */
    private val systemDefault: Locale = Locale.getDefault()

    fun wrap(base: Context): Context {
        val lang = SettingsStore.readLanguage(base)
        if (lang != "fa" && lang != "en") {
            // Back to "Phone language": undo the JVM default set for fa/en,
            // or dates and numbers kept the old language until a restart.
            Locale.setDefault(base.resources.configuration.locales[0] ?: systemDefault)
            return base
        }
        val locale = Locale.forLanguageTag(lang)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    /** True when the UI is currently Persian (for the Persian calendar, etc). */
    fun isPersian(context: Context): Boolean =
        context.resources.configuration.locales[0].language == "fa"
}
