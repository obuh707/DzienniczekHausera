package pl.hauser.dzienniczek.data

/**
 * Pięć stanów dzienniczka Hausera (Hauser i wsp., Clin Neuropharmacol 2000).
 * [code] trafia do bazy – nie zmieniaj istniejących wartości.
 */
enum class HauserState(
    val code: String,
    val label: String,
    val description: String,
    val isAwake: Boolean,
) {
    SLEEP("sleep", "Sen", "Spałem / spałam", isAwake = false),
    OFF("off", "OFF", "Słaba ruchomość, sztywność, spowolnienie", isAwake = true),
    ON("on", "ON", "Dobra ruchomość, bez ruchów mimowolnych", isAwake = true),
    ON_NON_TROUBLESOME_DYSK(
        "on_dysk_ok", "ON z dyskinezami niekłopotliwymi",
        "Ruchy mimowolne, ale nie przeszkadzają", isAwake = true,
    ),
    ON_TROUBLESOME_DYSK(
        "on_dysk_bad", "ON z dyskinezami kłopotliwymi",
        "Ruchy mimowolne utrudniają funkcjonowanie", isAwake = true,
    );

    companion object {
        fun fromCode(code: String): HauserState =
            entries.firstOrNull { it.code == code }
                ?: throw IllegalArgumentException("Nieznany stan: $code")
    }
}
