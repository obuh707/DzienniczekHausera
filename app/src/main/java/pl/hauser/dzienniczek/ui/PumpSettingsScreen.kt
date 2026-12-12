package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pl.hauser.dzienniczek.data.FieldCheck
import pl.hauser.dzienniczek.data.PumpConfig
import pl.hauser.dzienniczek.data.PumpInput
import pl.hauser.dzienniczek.data.PumpProfile
import pl.hauser.dzienniczek.ui.theme.Muted

/**
 * Ustawienia pompy: wartości wpisuje się raz, tak jak zaprogramował je lekarz.
 * Formularz trzyma tekst (nie liczby), żeby dało się swobodnie pisać "0," w trakcie wpisywania.
 */
@Composable
fun PumpSettingsScreen(
    initial: PumpConfig,
    onSave: (PumpConfig) -> Unit,
    onBack: () -> Unit,
) {
    var enabled by rememberSaveable { mutableStateOf(initial.enabled) }
    var drug by rememberSaveable { mutableStateOf(initial.drugName) }
    var low by rememberSaveable { mutableStateOf(PumpInput.format(initial.rates.getValue(PumpProfile.LOW))) }
    var base by rememberSaveable { mutableStateOf(PumpInput.format(initial.rates.getValue(PumpProfile.BASE))) }
    var high by rememberSaveable { mutableStateOf(PumpInput.format(initial.rates.getValue(PumpProfile.HIGH))) }
    var extra by rememberSaveable { mutableStateOf(PumpInput.format(initial.extraDoseMl)) }

    val lowCheck = PumpInput.checkRate(low)
    val baseCheck = PumpInput.checkRate(base)
    val highCheck = PumpInput.checkRate(high)
    val extraCheck = PumpInput.checkExtraDose(extra)
    val allOk = !enabled || listOf(lowCheck, baseCheck, highCheck, extraCheck).all { it is FieldCheck.Ok } &&
        drug.isNotBlank()
    val warning = PumpInput.orderWarning(lowCheck.valueOrNull(), baseCheck.valueOrNull(), highCheck.valueOrNull())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Wróć") }
        Text("Pompa z lekiem", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 4.dp))
        Text(
            "Wpisz wartości zaprogramowane w pompie przez lekarza. Aplikacja tylko je zapisuje " +
                "przy każdym wpisie – nie zmienia ustawień pompy.",
            style = MaterialTheme.typography.bodyMedium, color = Muted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(value = enabled, role = Role.Switch, onValueChange = { enabled = it }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Leczę się pompą", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                // onCheckedChange = null: przełącza cały wiersz (większy obszar dotyku).
                Switch(checked = enabled, onCheckedChange = null)
            }
        }

        if (enabled) {
            SettingsCard {
                OutlinedTextField(
                    value = drug, onValueChange = { drug = it },
                    label = { Text("Lek") },
                    singleLine = true,
                    isError = drug.isBlank(),
                    supportingText = { Text("np. Produodopa, apomorfina") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SettingsCard {
                Text("Prędkość podawania", style = MaterialTheme.typography.titleMedium)
                RateField("Profil niski", low, lowCheck) { low = it }
                RateField("Profil podstawowy", base, baseCheck) { base = it }
                RateField("Profil wysoki", high, highCheck) { high = it }
                if (warning != null) {
                    Text(warning, style = MaterialTheme.typography.labelMedium, color = Color(0xFFB4530F))
                }
            }

            SettingsCard {
                Text("Dawka dodatkowa", style = MaterialTheme.typography.titleMedium)
                NumberField(
                    label = "Objętość jednej dawki",
                    value = extra, check = extraCheck, unit = "ml",
                    hint = "0 – jeśli lekarz nie włączył dawki dodatkowej",
                    imeAction = ImeAction.Done,
                ) { extra = it }
            }
        }

        Button(
            onClick = {
                val cfg = if (!enabled) {
                    initial.copy(enabled = false)
                } else {
                    initial.copy(
                        enabled = true,
                        drugName = drug.trim(),
                        rates = mapOf(
                            PumpProfile.LOW to lowCheck.valueOrNull()!!,
                            PumpProfile.BASE to baseCheck.valueOrNull()!!,
                            PumpProfile.HIGH to highCheck.valueOrNull()!!,
                        ),
                        extraDoseMl = extraCheck.valueOrNull()!!,
                    )
                }
                onSave(cfg)
                onBack()
            },
            enabled = allOk,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(14.dp),
        ) { Text("Zapisz", style = MaterialTheme.typography.titleMedium) }
    }
}

private fun FieldCheck.valueOrNull(): Double? = (this as? FieldCheck.Ok)?.value

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun RateField(label: String, value: String, check: FieldCheck, onChange: (String) -> Unit) =
    NumberField(label, value, check, unit = "ml/h", hint = null, imeAction = ImeAction.Next, onChange = onChange)

@Composable
private fun NumberField(
    label: String,
    value: String,
    check: FieldCheck,
    unit: String,
    hint: String?,
    imeAction: ImeAction,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        // Tylko cyfry i jeden separator – reszta jest ignorowana już przy pisaniu.
        onValueChange = { new -> if (new.length <= 6 && new.all { it.isDigit() || it == ',' || it == '.' }) onChange(new) },
        label = { Text(label) },
        suffix = { Text(unit) },
        singleLine = true,
        isError = check is FieldCheck.Error,
        supportingText = {
            when {
                check is FieldCheck.Error -> Text(check.message)
                hint != null -> Text(hint)
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        modifier = Modifier.fillMaxWidth(),
    )
}
