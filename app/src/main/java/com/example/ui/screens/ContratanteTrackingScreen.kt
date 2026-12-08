package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.example.data.maps.FreeAddressSearch
import com.example.ui.ApitoViewModel
import java.util.Locale

@Composable
fun ContratanteTrackingScreen(
    matchId: String,
    viewModel: ApitoViewModel,
    onBack: () -> Unit
) {
    LaunchedEffect(matchId) {
        viewModel.loadMatchDetail(matchId)
    }

    val match by viewModel.activeMatch.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack) { Text("Voltar") }
            Spacer(Modifier.width(12.dp))
            Text("Acompanhamento da partida", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        if (match == null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator()
                Text("Carregando dados sincronizados da partida...")
            }
            return@Column
        }

        val current = match!!
        val (title, description) = when (current.status.lowercase()) {
            "awaiting_payment", "pendente" -> "Aguardando pagamento" to
                "A partida ainda não foi liberada para os árbitros. A disponibilidade só ocorre após a confirmação do PIX pelo servidor."
            "aberta" -> "Pagamento confirmado · buscando árbitro" to
                "Sua partida está publicada. Um árbitro poderá aceitá-la pelo painel de solicitações."
            "aceita" -> "Árbitro confirmado" to
                "A contratação foi aceita. Confira o nome do árbitro e combine a chegada ao local."
            "em_andamento" -> "Partida em andamento" to
                "O árbitro iniciou a partida após os check-ins exigidos."
            "finalizada" -> "Partida finalizada" to
                "A partida foi encerrada pelo árbitro."
            "cancelada" -> "Partida cancelada" to
                "Esta contratação foi cancelada. Consulte o suporte para qualquer questão financeira."
            else -> "Status da partida" to "Estado atual: ${current.status}"
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(description, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Text("Árbitro: ${current.refereeName.ifBlank { "Aguardando aceite" }}")
                Text("Modalidade: ${current.modality}")
                Text("Local: ${current.location}")
                if (current.address.isNotBlank()) Text("Endereço: ${current.address}")
                val context = LocalContext.current
                OutlinedButton(
                    onClick = {
                        FreeAddressSearch.openInMaps(
                            context,
                            current.latitude,
                            current.longitude,
                            current.address,
                            current.location
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Como chegar (mapa gratuito)")
                }
                Text("Data: ${current.date} · ${current.time}")
                Text("Valor: R$ ${String.format(Locale("pt", "BR"), "%.2f", current.price)}")
                Text("Check-in contratante: ${if (current.contractorCheckin) "confirmado" else "pendente"}")
                Text("Check-in árbitro: ${if (current.refereeCheckin) "confirmado" else "pendente"}")
            }
        }

        if (current.status.lowercase() in listOf("awaiting_payment", "pendente")) {
            Button(
                onClick = { viewModel.updateMatchStatus(matchId, "cancelada") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancelar solicitação ainda não paga")
            }
        }
    }
}
