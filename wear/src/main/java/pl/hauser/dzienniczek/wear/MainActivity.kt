package pl.hauser.dzienniczek.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import pl.hauser.analysis.MotionTest
import java.util.Locale

private val Blue = Color(0xFF5AA3E8)
private val Soft = Color(0xFFB8C2CE)

class MainActivity : ComponentActivity() {
    private val vm: RotationTestViewModel by viewModels()
    private val motionVm: MotionTestViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Ekran nie gaśnie w trakcie testu.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = WatchPrefs(this)
        setContent {
            MaterialTheme {
                var screen by rememberSaveable { mutableStateOf(WatchScreen.MENU) }
                var leftHand by remember { mutableStateOf(prefs.leftHand) }
                val toMenu = {
                    vm.reset()
                    motionVm.reset()
                    screen = WatchScreen.MENU
                }
                // Gest „wstecz” (przesunięcie w prawo) wraca do menu.
                BackHandler(enabled = screen != WatchScreen.MENU) { toMenu() }

                when (screen) {
                    WatchScreen.MENU -> MenuScreen(
                        leftHand = leftHand,
                        onToggleHand = {
                            leftHand = !leftHand
                            prefs.leftHand = leftHand
                        },
                        onOpen = { target ->
                            when (target) {
                                WatchScreen.TUG -> motionVm.select(MotionTest.TUG)
                                WatchScreen.BALANCE -> motionVm.select(MotionTest.BALANCE)
                                else -> vm.reset()
                            }
                            screen = target
                        },
                    )

                    WatchScreen.ROTATION -> {
                        val phase by vm.phase.collectAsStateWithLifecycle()
                        TestScreen(phase, onStart = vm::start, onRetrySend = vm::retrySend, onReset = toMenu)
                    }

                    WatchScreen.TUG, WatchScreen.BALANCE -> {
                        val phase by motionVm.phase.collectAsStateWithLifecycle()
                        MotionScreen(
                            test = motionVm.test,
                            phase = phase,
                            onStart = motionVm::start,
                            onStop = motionVm::stop,
                            onRetrySend = motionVm::retrySend,
                            onDone = toMenu,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TestScreen(phase: TestPhase, onStart: () -> Unit, onRetrySend: () -> Unit, onReset: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (phase) {
            TestPhase.Ready -> Centered {
                Text("Obracanie dłoni", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Usiądź, łokieć na stole. 10 s, szybko i szeroko.", color = Soft, textAlign = TextAlign.Center, fontSize = 13.sp)
                Button(onClick = onStart, modifier = Modifier.size(ButtonDefaults.LargeButtonSize)) { Text("Start") }
            }

            is TestPhase.Countdown -> Centered {
                Text("Przygotuj się", color = Soft)
                Text("${phase.n}", fontSize = 64.sp, fontWeight = FontWeight.Bold)
            }

            is TestPhase.Recording -> {
                CircularProgressIndicator(
                    progress = phase.progress,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    indicatorColor = Blue,
                    strokeWidth = 8.dp,
                )
                Centered {
                    Text("Obracaj dłonią", color = Soft)
                    Text("${phase.secondsLeft}", fontSize = 72.sp, fontWeight = FontWeight.Bold)
                    Text("szybko i szeroko", color = Soft)
                }
            }

            TestPhase.Sending -> Centered { Text("Wysyłam do telefonu…", textAlign = TextAlign.Center) }

            is TestPhase.Done -> Centered {
                val m = phase.metrics
                if (m.isReliable) {
                    Text(String.format(Locale("pl", "PL"), "%.1f obr./s", m.frequencyHz), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("zakres ${m.amplitudeDeg.toInt()}°", color = Soft)
                } else {
                    Text("Za mało ruchów", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text("Spróbuj jeszcze raz", color = Soft)
                }
                if (phase.sent) {
                    Text("Zapisano w telefonie", color = Blue, fontSize = 13.sp)
                    Button(onClick = onReset) { Text("OK") }
                } else {
                    Text("Brak połączenia z telefonem", fontSize = 13.sp, textAlign = TextAlign.Center)
                    Button(onClick = onRetrySend) { Text("Wyślij") }
                }
            }

            is TestPhase.Failed -> Centered {
                Text(phase.message, textAlign = TextAlign.Center)
                Button(onClick = onReset) { Text("OK") }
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
