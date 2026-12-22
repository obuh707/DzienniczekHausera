package pl.hauser.dzienniczek.data

/**
 * Cotygodniowa ankieta objawów: każdy objaw oceniany 0–100 („brak” – „bardzo nasilony”),
 * średnio z ostatnich 7 dni. Własna lista objawów ruchowych i pozaruchowych – NIE jest to
 * zwalidowana skala kliniczna; wynik łączny służy do porównywania pacjenta z nim samym w czasie.
 */
data class Symptom(val key: String, val label: String, val group: String)

object Symptoms {
    const val MOTOR = "Ruch"
    const val SLEEP = "Sen i energia"
    const val MIND = "Nastrój i myślenie"
    const val AUTONOMIC = "Układ autonomiczny"
    const val OTHER = "Inne"

    /** Klucze trafiają do bazy – nie zmieniać istniejących; nowe objawy dopisywać na końcu. */
    val ALL = listOf(
        Symptom("tremor", "Drżenie", MOTOR),
        Symptom("rigidity", "Sztywność mięśni", MOTOR),
        Symptom("slowness", "Spowolnienie ruchów", MOTOR),
        Symptom("walking", "Trudności z chodzeniem", MOTOR),
        Symptom("freezing", "Zamrożenia chodu", MOTOR),
        Symptom("balance", "Równowaga, upadki", MOTOR),
        Symptom("dyskinesia", "Ruchy mimowolne (dyskinezy)", MOTOR),
        Symptom("handwriting", "Pisanie, drobne ruchy rąk", MOTOR),
        Symptom("speech", "Mowa (cicha, niewyraźna)", MOTOR),
        Symptom("swallowing", "Połykanie, ślinotok", MOTOR),
        Symptom("insomnia", "Sen w nocy, przebudzenia", SLEEP),
        Symptom("sleepiness", "Senność w dzień", SLEEP),
        Symptom("fatigue", "Zmęczenie", SLEEP),
        Symptom("restless_legs", "Niespokojne nogi, kurcze", SLEEP),
        Symptom("mood", "Obniżony nastrój", MIND),
        Symptom("anxiety", "Lęk, niepokój", MIND),
        Symptom("apathy", "Brak motywacji, apatia", MIND),
        Symptom("memory", "Pamięć, koncentracja", MIND),
        Symptom("hallucinations", "Omamy (widzenie, słyszenie)", MIND),
        Symptom("constipation", "Zaparcia", AUTONOMIC),
        Symptom("bladder", "Pęcherz (parcie, nocne oddawanie moczu)", AUTONOMIC),
        Symptom("dizziness", "Zawroty głowy przy wstawaniu", AUTONOMIC),
        Symptom("sweating", "Nadmierne pocenie", AUTONOMIC),
        Symptom("pain", "Ból", OTHER),
    )

    val GROUPS = listOf(MOTOR, SLEEP, MIND, AUTONOMIC, OTHER)

    fun byKey(key: String): Symptom? = ALL.firstOrNull { it.key == key }

    /** Wynik łączny = suma ocen (0 … 100 × liczba objawów). */
    fun total(scores: Map<String, Double>): Double = ALL.sumOf { scores[it.key] ?: 0.0 }

    /** Objawy od najbardziej dokuczliwych, z pominięciem ocen poniżej [min]. */
    fun ranked(scores: Map<String, Double>, min: Double = 1.0): List<Pair<Symptom, Double>> =
        ALL.mapNotNull { s -> scores[s.key]?.takeIf { it >= min }?.let { s to it } }.sortedByDescending { it.second }
}

/** Szybkie zdarzenia zapisywane jednym dotknięciem. [code] trafia do bazy. */
enum class EventType(val code: String, val label: String, val letter: String, val argb: Long) {
    FALL("fall", "Upadek", "U", 0xFFC62828),
    FREEZE("freeze", "Zamrożenie chodu", "Z", 0xFF6A1B9A),
    PROTEIN_MEAL("meal", "Posiłek białkowy", "P", 0xFF8D6E63),
    SIDE_EFFECT("side_effect", "Skutek uboczny", "S", 0xFFEF6C00),
    OTHER("other", "Inne", "I", 0xFF546E7A);

    companion object {
        fun fromCode(c: String): EventType = entries.firstOrNull { it.code == c } ?: OTHER
    }
}
