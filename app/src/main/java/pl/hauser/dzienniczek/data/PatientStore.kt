package pl.hauser.dzienniczek.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Imię i nazwisko pacjenta – do nagłówka raportu i PDF. Zostaje tylko w telefonie. */
class PatientStore(context: Context) {
    private val prefs = context.getSharedPreferences("patient", Context.MODE_PRIVATE)
    private val _name = MutableStateFlow(prefs.getString("name", "").orEmpty())
    val name: StateFlow<String> = _name.asStateFlow()

    fun setName(value: String) {
        val v = value.trim().take(MAX_LENGTH)
        prefs.edit().putString("name", v).apply()
        _name.value = v
    }

    companion object {
        const val MAX_LENGTH = 80
    }
}
