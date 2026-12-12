package pl.hauser.dzienniczek.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Wynik sprawdzenia jednego pola formularza. */
sealed interface FieldCheck {
    data class Ok(val value: Double) : FieldCheck
    data class Error(val message: String) : FieldCheck
}

/**
 * Parsowanie i sprawdzanie wartości wpisywanych w ustawieniach pompy.
 * Zakresy są celowo szerokie – aplikacja tylko zapisuje to, co zaprogramował lekarz,
 * a ma jedynie wyłapać literówki (np. 3,2 zamiast 0,32).
 */
object PumpInput {
    /** Pompa Vyafuser zmienia prędkość co 0,01 ml/h. */
    val RATE_RANGE = 0.01..2.0
    /** 0 = pacjent nie ma włączonej dawki dodatkowej. */
    val EXTRA_DOSE_RANGE = 0.0..3.0

    private val PL = Locale("pl", "PL")

    /** Akceptuje przecinek i kropkę: "0,32", "0.32", " ,32 ". */
    fun parseDecimal(text: String): Double? {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty()) return null
        return t.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /** Zaokrąglenie do 0,01 – dokładności pompy. */
    fun roundToStep(v: Double): Double = BigDecimal(v.toString()).setScale(2, RoundingMode.HALF_UP).toDouble()

    fun checkRate(text: String): FieldCheck = check(text, RATE_RANGE, "ml/h")

    fun checkExtraDose(text: String): FieldCheck = check(text, EXTRA_DOSE_RANGE, "ml")

    private fun check(text: String, range: ClosedFloatingPointRange<Double>, unit: String): FieldCheck {
        val v = parseDecimal(text) ?: return FieldCheck.Error("Wpisz liczbę, np. 0,32")
        val rounded = roundToStep(v)
        if (rounded !in range) {
            return FieldCheck.Error("Poza zakresem ${format(range.start)}–${format(range.endInclusive)} $unit")
        }
        return FieldCheck.Ok(rounded)
    }

    /** Ostrzeżenie (nie błąd), gdy profile nie rosną: niski ≤ podstawowy ≤ wysoki. */
    fun orderWarning(low: Double?, base: Double?, high: Double?): String? {
        if (low == null || base == null || high == null) return null
        return if (low > base || base > high) {
            "Zwykle niski ≤ podstawowy ≤ wysoki. Sprawdź, czy wartości nie są zamienione."
        } else {
            null
        }
    }

    /** Do wypełnienia pola: 0.32 → "0,32". */
    fun format(v: Double): String = String.format(PL, "%.2f", v)
}
