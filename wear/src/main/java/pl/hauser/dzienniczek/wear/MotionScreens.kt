package pl.hauser.dzienniczek.wear

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Text
import pl.hauser.analysis.MotionTest

private val Blue = Color(0xFF5AA3E8)
private val Soft = Color(0xFFB8C2CE)
private val StopRed = Color(0xFFD0453A)

enum class WatchScreen { MENU, ROTATION, TUG, BALANCE }

@Composable
fun MenuScreen(leftHand: Boolean, onToggleHand: () -> Unit, onOpen: (WatchScreen) -> Unit) {
    ScalingLazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text("Testy", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        item {
            Chip(
                onClick = { onOpen(WatchScreen.ROTATION) },
                label = { Text("Obracanie dłoni") },
                secondaryLabel = { Text("10 s") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Chip(
                onClick = { onOpen(WatchScreen.TUG) },
                label = { Text("Wstań i idź") },
                secondaryLabel = { Text("krzesło + 3 m") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Chip(
                onClick = { onOpen(WatchScreen.BALANCE) },
                label = { Text("Równowaga") },
                secondaryLabel = { Text("2 × 30 s w staniu") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Chip(
                onClick = onToggleHand,
                label = { Text(if (leftHand) "Zegarek: lewa ręka" else "Zegarek: prawa ręka") },
                secondaryLabel = { Text("dotknij, aby zmienić") },
                colors = ChipDefaults.secondaryChipColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun MotionScreen(
    test: MotionTest,
    phase: MotionPhase,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRetrySend: () -> Unit,
    onDone: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (phase) {
            MotionPhase.Intro -> Centered {
                if (test == MotionTest.TUG) {
                    Text("Wstań i idź", fontWeight = FontWeight.Bold)
                    Text(
                        "Usiądź na krześle. Po wibracji: wstań, 3 m, zawróć, wróć, usiądź i dotknij STOP.",
                        color = Soft, fontSize = 12.sp, textAlign = TextAlign.Center,
                    )
                } else {
                    Text("Równowaga", fontWeight = FontWeight.Bold)
                    Text(
                        "Stań przy ścianie, stopy razem, dłoń z zegarkiem na mostku. Podwójna wibracja = zamknij oczy.",
                        color = Soft, fontSize = 12.sp, textAlign = TextAlign.Center,
                    )
                }
                Button(onClick = onStart, modifier = Modifier.size(ButtonDefaults.DefaultButtonSize)) { Text("Start") }
            }

            is MotionPhase.Countdown -> Centered {
                Text(if (test == MotionTest.TUG) "Usiądź wygodnie" else "Stań stabilnie", color = Soft)
                Text("${phase.n}", fontSize = 64.sp, fontWeight = FontWeight.Bold)
            }

            // Cały ekran to przycisk STOP – łatwo trafić po usiądnięciu.
            is MotionPhase.Walking -> Box(
                Modifier
                    .fillMaxSize()
                    .clickable(role = Role.Button, onClick = onStop)
                    .semantics { contentDescription = "Stop" },
                contentAlignment = Alignment.Center,
            ) {
                Centered {
                    Text("${phase.seconds} s", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text("Po usiądnięciu", color = Soft)
                    Text("STOP", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = StopRed)
                    Text("(dotknij ekranu)", color = Soft, fontSize = 12.sp)
                }
            }

            is MotionPhase.Standing -> Centered {
                Text(if (phase.eyesClosed) "Oczy zamknięte" else "Oczy otwarte", color = if (phase.eyesClosed) Blue else Soft)
                Text("${phase.secondsLeft}", fontSize = 56.sp, fontWeight = FontWeight.Bold)
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(backgroundColor = StopRed),
                    modifier = Modifier.size(ButtonDefaults.SmallButtonSize),
                ) { Text("✕") }
            }

            MotionPhase.Sending -> Centered { Text("Wysyłam do telefonu…", textAlign = TextAlign.Center) }

            is MotionPhase.Done -> Centered {
                Text(phase.title, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(phase.summary, color = Soft, fontSize = 12.sp, textAlign = TextAlign.Center)
                if (!phase.reliable) Text("Wynik niepewny – powtórz test", fontSize = 12.sp, textAlign = TextAlign.Center)
                if (phase.sent) {
                    Text("Zapisano w telefonie", color = Blue, fontSize = 12.sp)
                    Button(onClick = onDone) { Text("OK") }
                } else {
                    Text("Brak połączenia z telefonem", fontSize = 12.sp, textAlign = TextAlign.Center)
                    Button(onClick = onRetrySend) { Text("Wyślij") }
                }
            }

            is MotionPhase.Failed -> Centered {
                Text(phase.message, textAlign = TextAlign.Center)
                Button(onClick = onDone) { Text("OK") }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}
