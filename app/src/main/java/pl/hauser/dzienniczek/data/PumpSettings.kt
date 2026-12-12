package pl.hauser.dzienniczek.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Profile pompy Vyafuser (Produodopa): niski, podstawowy, wysoki. */
enum class PumpProfile(val code: String, val label: String, val shortLabel: String) {
    LOW("low", "niski", "N"),
    BASE("base", "podstawowy", "P"),
    HIGH("high", "wysoki", "W");

    companion object {
        fun fromCode(code: String?): PumpProfile = entries.firstOrNull { it.code == code } ?: BASE
    }
}

/**
 * Ustawienia pompy wpisywane raz, tak jak zaprogramował je lekarz.
 * Pacjent w codziennym użyciu tylko przełącza profil.
 */
data class PumpConfig(
    val enabled: Boolean = false,
    val drugName: String = "Produodopa",
    val rates: Map<PumpProfile, Double> = mapOf(
        PumpProfile.LOW to 0.28,
        PumpProfile.BASE to 0.32,
        PumpProfile.HIGH to 0.36,
    ),
    val currentProfile: PumpProfile = PumpProfile.BASE,
    val extraDoseMl: Double = 0.3,
) {
    val currentRate: Double get() = rates.getValue(currentProfile)

    /** Np. "0,32 ml/h". */
    fun formatRate(rate: Double = currentRate): String = "%.2f ml/h".format(java.util.Locale("pl", "PL"), rate)
}

/** Proste przechowywanie w SharedPreferences; dane nie opuszczają telefonu. */
class PumpSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("pump", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<PumpConfig> = _config.asStateFlow()

    fun update(transform: (PumpConfig) -> PumpConfig) {
        val updated = transform(_config.value)
        save(updated)
        _config.value = updated
    }

    private fun load(): PumpConfig {
        val d = PumpConfig()
        return PumpConfig(
            enabled = prefs.getBoolean("enabled", d.enabled),
            drugName = prefs.getString("drug", d.drugName) ?: d.drugName,
            rates = PumpProfile.entries.associateWith { p ->
                prefs.getFloat("rate_${p.code}", d.rates.getValue(p).toFloat()).toDouble()
            },
            currentProfile = PumpProfile.fromCode(prefs.getString("profile", d.currentProfile.code)),
            extraDoseMl = prefs.getFloat("extra_ml", d.extraDoseMl.toFloat()).toDouble(),
        )
    }

    private fun save(c: PumpConfig) {
        prefs.edit().apply {
            putBoolean("enabled", c.enabled)
            putString("drug", c.drugName)
            c.rates.forEach { (p, r) -> putFloat("rate_${p.code}", r.toFloat()) }
            putString("profile", c.currentProfile.code)
            putFloat("extra_ml", c.extraDoseMl.toFloat())
        }.apply()
    }
}
