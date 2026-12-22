package pl.hauser.dzienniczek.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import pl.hauser.dzienniczek.DiaryApp
import pl.hauser.dzienniczek.health.HealthConnectSleep
import pl.hauser.dzienniczek.report.ReportScreen
import pl.hauser.dzienniczek.report.ReportViewModel
import pl.hauser.dzienniczek.ui.theme.DiaryTheme
import java.time.LocalDate

/** Ekrany aplikacji – na razie bez biblioteki nawigacji, wystarczy prosty przełącznik. */
private enum class Screen { TODAY, PUMP, INFUSIONS, MEDICATIONS, SURVEY, TESTS, TAP, REPORT, HEALTH_DIAG }

class MainActivity : ComponentActivity() {

    private val app get() = application as DiaryApp
    private val health by lazy { HealthConnectSleep(this) }

    private val vm: TodayViewModel by viewModels {
        viewModelFactory { initializer { TodayViewModel(app.repository, health) } }
    }
    private val testsVm: TestsViewModel by viewModels {
        viewModelFactory { initializer { TestsViewModel(app.repository) } }
    }
    private val tapVm: TapTestViewModel by viewModels {
        viewModelFactory { initializer { TapTestViewModel(app.repository) } }
    }
    private val infusionVm: InfusionViewModel by viewModels {
        viewModelFactory { initializer { InfusionViewModel(app.repository) } }
    }
    private val medsVm: MedicationsViewModel by viewModels {
        viewModelFactory { initializer { MedicationsViewModel(app.repository) } }
    }
    private val surveyVm: SurveyViewModel by viewModels {
        viewModelFactory { initializer { SurveyViewModel(app.repository) } }
    }
    private val eventsVm: EventsViewModel by viewModels {
        viewModelFactory { initializer { EventsViewModel(app.repository) } }
    }
    private val diagVm: HealthDiagnosticsViewModel by viewModels {
        viewModelFactory { initializer { HealthDiagnosticsViewModel(health) } }
    }
    private val reportVm: ReportViewModel by viewModels {
        viewModelFactory { initializer { ReportViewModel(app.repository, health) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleReminderIntent(intent)
        setContent {
            DiaryTheme {
                AskForNotifications()
                var screen by rememberSaveable { mutableStateOf(Screen.TODAY) }
                BackHandler(enabled = screen != Screen.TODAY) {
                    if (screen == Screen.TAP) tapVm.reset()
                    screen = when (screen) {
                        Screen.TAP -> Screen.TESTS
                        Screen.HEALTH_DIAG -> Screen.REPORT
                        else -> Screen.TODAY
                    }
                }
                val todayUi by vm.ui.collectAsStateWithLifecycle()
                // Karta leków pokazuje przyjęcia z dnia oglądanego na ekranie „Dziś”.
                LaunchedEffect(todayUi?.date) {
                    todayUi?.date?.let {
                        medsVm.setDate(it)
                        eventsVm.setDate(it)
                    }
                }
                BackHandler(enabled = screen == Screen.TODAY && todayUi?.isToday == false) { vm.backToToday() }

                val healthLauncher = rememberLauncherForActivityResult(HealthConnectSleep.permissionContract()) {
                    vm.refreshSleep(manual = true)
                    reportVm.load()
                    if (screen == Screen.HEALTH_DIAG) diagVm.run()
                }

                when (screen) {
                    Screen.TODAY -> {
                        val state by vm.ui.collectAsStateWithLifecycle()
                        val sleep by vm.sleepSuggestion.collectAsStateWithLifecycle()
                        val healthStatus by vm.healthStatus.collectAsStateWithLifecycle()
                        val sleepInfo by vm.sleepInfo.collectAsStateWithLifecycle()
                        val patientName by app.repository.patientName.collectAsStateWithLifecycle()
                        val infusions by infusionVm.sites.collectAsStateWithLifecycle()
                        val medications by medsVm.medications.collectAsStateWithLifecycle()
                        val intakes by medsVm.intakes.collectAsStateWithLifecycle()
                        val latestSurvey by surveyVm.latest.collectAsStateWithLifecycle()
                        val changes by surveyVm.changes.collectAsStateWithLifecycle()
                        val events by eventsVm.events.collectAsStateWithLifecycle()
                        state?.let {
                            TodayScreen(
                                state = it,
                                onPick = vm::pick,
                                onSelectSlot = vm::selectSlot,
                                onOpenPumpSettings = { screen = Screen.PUMP },
                                onProfile = vm::changeProfile,
                                onExtraDose = vm::recordExtraDose,
                                sleep = sleep,
                                healthStatus = healthStatus,
                                sleepInfo = sleepInfo,
                                onConnectHealth = { healthLauncher.launch(HealthConnectSleep.PERMISSIONS) },
                                onSyncSleep = { vm.refreshSleep(manual = true) },
                                onApproveSleep = vm::approveSleep,
                                onDismissSleep = vm::dismissSleep,
                                onOpenTests = { screen = Screen.TESTS },
                                onOpenReport = {
                                    reportVm.load()
                                    screen = Screen.REPORT
                                },
                                onPreviousDay = { vm.previousDay() },
                                onNextDay = { vm.nextDay() },
                                onToday = vm::backToToday,
                                onClear = vm::clearSelected,
                                patientName = patientName,
                                onPatientName = { app.repository.setPatientName(it) },
                                lastInfusion = infusions.firstOrNull(),
                                onOpenInfusions = { screen = Screen.INFUSIONS },
                                medications = medications,
                                intakes = intakes,
                                onRecordIntake = medsVm::record,
                                onDeleteIntake = medsVm::deleteIntake,
                                onOpenMedications = { screen = Screen.MEDICATIONS },
                                latestSurvey = latestSurvey,
                                changes = changes,
                                onOpenSurvey = { screen = Screen.SURVEY },
                                events = events,
                                onAddEvent = eventsVm::add,
                                onDeleteEvent = eventsVm::delete,
                            )
                        }
                    }

                    Screen.PUMP -> {
                        val state by vm.ui.collectAsStateWithLifecycle()
                        state?.let {
                            PumpSettingsScreen(
                                initial = it.pump,
                                onSave = vm::savePumpConfig,
                                onBack = { screen = Screen.TODAY },
                            )
                        }
                    }

                    Screen.HEALTH_DIAG -> {
                        val result by diagVm.result.collectAsStateWithLifecycle()
                        HealthDiagnosticsScreen(
                            result = result,
                            onRefresh = diagVm::run,
                            onGrant = { healthLauncher.launch(HealthConnectSleep.PERMISSIONS + HealthConnectSleep.ACTIVITY_PERMISSIONS) },
                            onBack = {
                                reportVm.load()
                                screen = Screen.REPORT
                            },
                        )
                    }

                    Screen.SURVEY -> {
                        val latest by surveyVm.latest.collectAsStateWithLifecycle()
                        SurveyScreen(latest = latest, onSave = surveyVm::save, onBack = { screen = Screen.TODAY })
                    }

                    Screen.MEDICATIONS -> {
                        val medications by medsVm.medications.collectAsStateWithLifecycle()
                        MedicationsScreen(
                            medications = medications,
                            onAdd = medsVm::add,
                            onRemove = medsVm::remove,
                            onBack = { screen = Screen.TODAY },
                        )
                    }

                    Screen.INFUSIONS -> {
                        val sites by infusionVm.sites.collectAsStateWithLifecycle()
                        InfusionSitesScreen(
                            sites = sites,
                            onAdd = infusionVm::add,
                            onDelete = infusionVm::delete,
                            onBack = { screen = Screen.TODAY },
                        )
                    }

                    Screen.TESTS -> {
                        val items by testsVm.items.collectAsStateWithLifecycle()
                        TestsScreen(
                            items,
                            onToggleBaseline = testsVm::toggleBaseline,
                            onToggleTapBaseline = testsVm::toggleTapBaseline,
                            onToggleMotionBaseline = testsVm::toggleMotionBaseline,
                            onStartTapTest = {
                                tapVm.reset()
                                screen = Screen.TAP
                            },
                            onBack = { screen = Screen.TODAY },
                        )
                    }

                    Screen.TAP -> {
                        val phase by tapVm.phase.collectAsStateWithLifecycle()
                        val hand by tapVm.hand.collectAsStateWithLifecycle()
                        TapTestScreen(
                            phase = phase,
                            hand = hand,
                            onHand = tapVm::setHand,
                            onStart = tapVm::start,
                            onTouch = tapVm::onTouch,
                            onAgain = tapVm::reset,
                            onRecordState = { st ->
                                vm.recordNow(st)
                                vm.backToToday()
                                screen = Screen.TODAY
                            },
                            onOpenDiary = {
                                vm.backToToday()
                                screen = Screen.TODAY
                            },
                            onBack = {
                                tapVm.reset()
                                screen = Screen.TESTS
                            },
                        )
                    }

                    Screen.REPORT -> {
                        val data by reportVm.data.collectAsStateWithLifecycle()
                        val range by reportVm.range.collectAsStateWithLifecycle()
                        val message by reportVm.message.collectAsStateWithLifecycle()
                        val activityStatus by reportVm.activityStatus.collectAsStateWithLifecycle()
                        val context = LocalContext.current
                        ReportScreen(
                            data = data,
                            range = range,
                            message = message,
                            onDays = reportVm::setDays,
                            onRange = reportVm::setRange,
                            onExport = { uri -> reportVm.exportPdf(context.applicationContext, uri) },
                            onBack = { screen = Screen.TODAY },
                            onEditDay = { day ->
                                vm.goToDate(day)
                                screen = Screen.TODAY
                            },
                            activityStatus = activityStatus,
                            onRequestActivity = {
                                healthLauncher.launch(HealthConnectSleep.PERMISSIONS + HealthConnectSleep.ACTIVITY_PERMISSIONS)
                            },
                            onDiagnostics = {
                                diagVm.run()
                                screen = Screen.HEALTH_DIAG
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        surveyVm.refreshChanges()
        // Mi Fitness mógł w międzyczasie zsynchronizować sen do Health Connect.
        vm.refreshSleep()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleReminderIntent(intent)
    }

    /** Powiadomienie „Inny…” otwiera aplikację na polu, o które pytało. */
    private fun handleReminderIntent(intent: Intent?) {
        val date = intent?.getStringExtra(EXTRA_DATE) ?: return
        val slot = intent.getIntExtra(EXTRA_SLOT, -1)
        if (slot >= 0) vm.openFromReminder(LocalDate.parse(date), slot)
    }

    companion object {
        const val EXTRA_DATE = "date"
        const val EXTRA_SLOT = "slot"
    }
}

/** Android 13+ wymaga zgody na powiadomienia – bez niej przypomnienia się nie pokażą. */
@Composable
private fun AskForNotifications() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
