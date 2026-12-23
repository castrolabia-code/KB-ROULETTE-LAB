package com.castrolabs.kbrl.app.settings

import android.content.Context
import android.content.SharedPreferences
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.RouletteRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Estilo visual del paño. Solo afecta al dibujo: la geometría y los cálculos son los mismos. */
enum class TableStyle { CLASSIC, MINIMAL }

/** Duración de la animación de giro de la ruleta 2D (la animación nunca influye en el resultado). */
enum class SpinSpeed(val millis: Int) { SLOW(4200), NORMAL(2600), FAST(1100) }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val tableStyle: TableStyle = TableStyle.CLASSIC,
    val animations: Boolean = true,
    val rulesId: String = RouletteRules.EUROPEAN.id,
    val currency: CurrencySpec = CurrencySpec.VIRTUAL_UNITS,
    /** Modo estadístico: Básico (false) o Avanzado (true). Cambiarlo no recalcula nada. */
    val statsAdvanced: Boolean = false,
    val spinSpeed: SpinSpeed = SpinSpeed.NORMAL,
) {
    val rules: RouletteRules get() = RouletteRules.PRESETS.firstOrNull { it.id == rulesId } ?: RouletteRules.EUROPEAN
}

/** Persistencia local de la configuración (SharedPreferences, sin dependencias externas). */
class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = state.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(state.value)
        write(next)
        state.value = next
    }

    private fun read(): AppSettings {
        val default = AppSettings()
        return AppSettings(
            themeMode = enumOr(prefs.getString("theme", null), default.themeMode),
            tableStyle = enumOr(prefs.getString("tableStyle", null), default.tableStyle),
            animations = prefs.getBoolean("animations", default.animations),
            rulesId = prefs.getString("rules", null) ?: default.rulesId,
            currency = prefs.getString("currency", null)?.let { CurrencyCodec.decodeOrNull(it) } ?: default.currency,
            statsAdvanced = prefs.getBoolean("statsAdvanced", default.statsAdvanced),
            spinSpeed = enumOr(prefs.getString("spinSpeed", null), default.spinSpeed),
        )
    }

    private fun write(s: AppSettings) {
        prefs.edit()
            .putString("theme", s.themeMode.name)
            .putString("tableStyle", s.tableStyle.name)
            .putBoolean("animations", s.animations)
            .putString("rules", s.rulesId)
            .putString("currency", CurrencyCodec.encode(s.currency))
            .putBoolean("statsAdvanced", s.statsAdvanced)
            .putString("spinSpeed", s.spinSpeed.name)
            .apply()
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}

/** Serialización simple de monedas: campos separados por tabuladores. */
object CurrencyCodec {
    fun encode(c: CurrencySpec): String = listOf(
        c.code, c.symbol, c.decimals.toString(), c.symbolBefore.toString(), c.groupingSeparator.toString(),
        c.decimalSeparator.toString(), c.chipDenominations.joinToString(" ") { it.toBigDecimal().toPlainString() },
    ).joinToString("\t")

    fun decodeOrNull(text: String): CurrencySpec? = runCatching {
        val f = text.split('\t')
        CurrencySpec(
            code = f[0], symbol = f[1], decimals = f[2].toInt(), symbolBefore = f[3].toBooleanStrict(),
            groupingSeparator = f[4].single(), decimalSeparator = f[5].single(),
            chipDenominations = f[6].split(' ').filter { it.isNotBlank() }.map { Money.parse(it) },
        )
    }.getOrNull()
}
