package pl.hauser.dzienniczek.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.hauser.dzienniczek.ui.theme.DiaryTheme

/**
 * Health Connect wymaga ekranu, który wyjaśnia, po co aplikacja chce dostęp do danych
 * (otwierany z ustawień Health Connect). Bez niego okno zgody się nie pokaże.
 */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DiaryTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.safeDrawingPadding().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Dostęp do danych o śnie", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Dzienniczek stanów on-off odczytuje z Health Connect sesje snu, kroki i tętno " +
                                "(np. zapisane przez aplikację zegarka). Sen służy do propozycji pól „Sen” " +
                                "w dzienniczku – każdą zatwierdzasz sam. Kroki i tętno pokazujemy w raporcie " +
                                "obok stanów ON/OFF.",
                        )
                        Text(
                            "Dane zostają w telefonie. Aplikacja niczego nie zapisuje do Health Connect " +
                                "i nie wysyła danych do internetu. Dostęp możesz cofnąć w każdej chwili " +
                                "w ustawieniach Health Connect.",
                        )
                        Button(onClick = { finish() }) { Text("Zamknij") }
                    }
                }
            }
        }
    }
}
