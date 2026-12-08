package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Stadium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.maps.AddressSuggestion
import com.example.data.maps.FreeAddressSearch
import com.example.ui.ApitoViewModel
import com.example.ui.theme.*
import com.example.util.DynamicPricingCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CriarPartidaModal(
    viewModel: ApitoViewModel,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var locationName by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    // Endereço gratuito (OpenStreetMap/Nominatim, sem chave e sem Google):
    // a sugestão escolhida grava as coordenadas; sem escolha, o texto vai
    // como endereço e latitude/longitude ficam nulas.
    var addressSuggestions by remember { mutableStateOf<List<AddressSuggestion>>(emptyList()) }
    var selectedLatitude by remember { mutableStateOf<Double?>(null) }
    var selectedLongitude by remember { mutableStateOf<Double?>(null) }
    var isSearchingAddress by remember { mutableStateOf(false) }
    val addressScope = rememberCoroutineScope()

    LaunchedEffect(address) {
        if (address.trim().length < 3) {
            addressSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(500)
        isSearchingAddress = true
        addressSuggestions = FreeAddressSearch.search(address)
        isSearchingAddress = false
    }
    var selectedModality by remember { mutableStateOf("Society 7") }
    var selectedDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var selectedTimeHour by remember { mutableStateOf(20) }
    var selectedTimeMinute by remember { mutableStateOf(30) }
    
    val dateDisplay = remember(selectedDateMillis) { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(selectedDateMillis)) }
    val timeDisplay = remember(selectedTimeHour, selectedTimeMinute) { String.format("%02d:%02d", selectedTimeHour, selectedTimeMinute) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    
    // Sem provedor de mapas/geocodificação, não estimamos distância nem cobramos deslocamento.
    val estimatedDistanceKm = 0.0

    var durationHoursInput by remember { mutableStateOf("1") }
    val parsedDurationHours = durationHoursInput.toDoubleOrNull()
    val isDurationValid = parsedDurationHours != null &&
        parsedDurationHours.isFinite() &&
        parsedDurationHours in 1.0..8.0 &&
        parsedDurationHours % 1.0 == 0.0
    val durationHours = if (isDurationValid) parsedDurationHours!! else 1.0
    var matchLevel by remember { mutableStateOf("Amador") }
    var isSubmitting by remember { mutableStateOf(false) }

    val hoursUntilMatch = remember(selectedDateMillis, selectedTimeHour, selectedTimeMinute) {
        val kickoff = java.util.Calendar.getInstance().apply {
            timeInMillis = selectedDateMillis
            set(java.util.Calendar.HOUR_OF_DAY, selectedTimeHour)
            set(java.util.Calendar.MINUTE, selectedTimeMinute)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        (kickoff - System.currentTimeMillis()) / 3_600_000.0
    }
    val pricingBreakdown by remember(selectedModality, timeDisplay, durationHours, hoursUntilMatch) {
        derivedStateOf {
            DynamicPricingCalculator.calculate(
                modality = selectedModality,
                time = timeDisplay,
                estimatedKm = estimatedDistanceKm,
                durationHours = durationHours,
                hoursUntilMatch = hoursUntilMatch
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ApitoSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ApitoGreen.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.SportsSoccer, contentDescription = null, tint = ApitoGreen, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "NOVA PARTIDA",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            color = ApitoTextPrimary
                        )
                        Text(
                            text = "Cadastro da partida e cobrança PIX",
                            fontSize = 11.sp,
                            color = ApitoTextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Arena Name
            OutlinedTextField(
                value = locationName,
                onValueChange = { locationName = it },
                label = { Text("Nome da Arena / Clube") },
                leadingIcon = { Icon(Icons.Filled.Stadium, contentDescription = null, tint = ApitoCyan) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("match_location_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ApitoGreen,
                    unfocusedBorderColor = ApitoBorder,
                    focusedLabelColor = ApitoGreen
                ),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Endereço com busca gratuita (OpenStreetMap/Nominatim, sem chave
            // e sem Google). Escolher uma sugestão grava as coordenadas;
            // sem escolha, o texto digitado vai como endereço.
            OutlinedTextField(
                value = address,
                onValueChange = {
                    address = it
                    // O texto mudou depois da escolha: as coordenadas antigas
                    // não valem mais para o novo endereço.
                    selectedLatitude = null
                    selectedLongitude = null
                },
                label = { Text("Endereço completo da partida") },
                leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null, tint = ApitoGreen) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("match_address_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ApitoGreen,
                    unfocusedBorderColor = ApitoBorder,
                    focusedLabelColor = ApitoGreen
                ),
                singleLine = true
            )
            if (isSearchingAddress) {
                Text(
                    text = "Buscando endereço…",
                    fontSize = 11.sp,
                    color = ApitoTextSecondary,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
            }
            if (addressSuggestions.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated)
                ) {
                    Column(modifier = Modifier.padding(6.dp)) {
                        addressSuggestions.forEach { suggestion ->
                            TextButton(
                                onClick = {
                                    address = suggestion.address
                                    selectedLatitude = suggestion.latitude
                                    selectedLongitude = suggestion.longitude
                                    addressSuggestions = emptyList()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = suggestion.displayName,
                                    fontSize = 12.sp,
                                    color = ApitoTextPrimary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
            if (selectedLatitude != null && selectedLongitude != null) {
                Text(
                    text = "Localização encontrada no mapa — toque em “Como chegar” na partida para abrir o OpenStreetMap.",
                    fontSize = 11.sp,
                    color = ApitoGreen,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Modality Selection
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Society 7", "Campo", "Futsal").forEach { modality ->
                    val isSelected = selectedModality == modality
                    Button(
                        onClick = { selectedModality = modality },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) ApitoGreen else ApitoSurfaceElevated,
                            contentColor = if (isSelected) ApitoBackground else ApitoTextPrimary
                        )
                    ) {
                        Text(modality, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Date & Time pickers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ApitoBorder)
                ) {
                    Icon(Icons.Filled.CalendarToday, null, tint = ApitoCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(dateDisplay, fontSize = 13.sp, color = ApitoTextPrimary)
                }

                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ApitoBorder)
                ) {
                    Icon(Icons.Filled.AccessTime, null, tint = ApitoGold, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(timeDisplay, fontSize = 13.sp, color = ApitoTextPrimary)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = ApitoCyan, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        "Mapa gratuito (OpenStreetMap, sem chave e sem Google). O endereço é buscado no Nominatim e abre no mapa externo; não gera custo por uso.",
                        fontSize = 11.sp,
                        color = ApitoTextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Duração do Jogo
            OutlinedTextField(
                value = durationHoursInput,
                onValueChange = { durationHoursInput = it },
                label = { Text("Duração (horas inteiras)") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                isError = !isDurationValid
            )
            if (!isDurationValid) {
                Text(
                    text = "Informe um número inteiro entre 1 e 8 horas. O sistema ainda não aceita frações de hora.",
                    fontSize = 11.sp,
                    color = ApitoGold,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // DYNAMIC PRICING CARD BREAKDOWN
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = ApitoBackground),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ApitoGold.copy(alpha = 0.4f)))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.FlashOn, contentDescription = null, tint = ApitoGold, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tarifa Dinâmica Calculada", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ApitoGold)
                        }
                        Text(
                            text = pricingBreakdown.surgeLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (pricingBreakdown.surgeMultiplier > 1.0) ApitoGold else ApitoTextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tarifa Base (${selectedModality})", fontSize = 12.sp, color = ApitoTextSecondary)
                        Text("R$ ${String.format("%.2f", pricingBreakdown.basePrice)}", fontSize = 12.sp, color = ApitoTextPrimary)
                    }

                    if (pricingBreakdown.timeSurcharge > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Horário: ${pricingBreakdown.timeLabel}", fontSize = 12.sp, color = ApitoTextSecondary)
                            Text("+ R$ ${String.format("%.2f", pricingBreakdown.timeSurcharge)}", fontSize = 12.sp, color = ApitoCyan)
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ApitoBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Total da cobrança PIX", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ApitoTextPrimary)
                            Text("Este valor não representa repasse ao árbitro", fontSize = 11.sp, color = ApitoTextMuted)
                        }
                        Text(
                            text = "R$ ${String.format("%.2f", pricingBreakdown.totalSuggestedPrice)}",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = ApitoGreen
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // CTA Submit Button
            Button(
                onClick = {
                    if (locationName.isBlank() || address.isBlank()) {
                        Toast.makeText(context, "Preencha o local e o endereço da partida.", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    if (hoursUntilMatch <= 0.0) {
                        Toast.makeText(context, "Escolha uma data e horário futuros.", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    if (!isDurationValid) {
                        Toast.makeText(context, "Informe uma duração inteira entre 1 e 8 horas.", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSubmitting = true
                    viewModel.publishMatch(
                        location = locationName.trim(),
                        address = address,
                        date = dateDisplay,
                        time = timeDisplay,
                        modality = selectedModality,
                        price = pricingBreakdown.totalSuggestedPrice,
                        durationHours = durationHours,
                        level = matchLevel,
                        latitude = selectedLatitude,
                        longitude = selectedLongitude,
                        onSuccess = { match ->
                            // A tela de pagamento é o único ponto que solicita a cobrança,
                            // evitando duas requisições concorrentes para a mesma partida.
                            isSubmitting = false
                            onCreated(match.id)
                        },
                        onError = { err ->
                            isSubmitting = false
                            Toast.makeText(context, "Erro ao publicar partida: $err", Toast.LENGTH_SHORT).show()
                        }
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("publish_match_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ApitoGreen,
                    contentColor = ApitoBackground
                ),
                enabled = !isSubmitting && hoursUntilMatch > 0.0 && isDurationValid
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = ApitoBackground)
                } else {
                    Icon(Icons.Filled.SportsSoccer, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Ir para Pagamento (R$ ${String.format("%.2f", pricingBreakdown.totalSuggestedPrice)})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}
