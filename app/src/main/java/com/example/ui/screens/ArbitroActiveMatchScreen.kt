package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.ApitoViewModel

@Composable
fun ArbitroActiveMatchScreen(
    matchId: String,
    viewModel: ApitoViewModel,
    onBack: () -> Unit
) {
    LaunchedEffect(matchId) {
        viewModel.loadMatchDetail(matchId)
    }
    
    val match by viewModel.activeMatch.collectAsState()
    
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Controle de Partida", style = MaterialTheme.typography.headlineSmall)
        
        when (match?.status) {
            "incoming_offer" -> {
                // Estado 1: Chamado Recebido
                Text("Novo Chamado!")
                Button(onClick = { viewModel.acceptMatch(matchId) }) {
                    Text("Aceitar")
                }
                Button(onClick = { viewModel.rejectMatch(matchId) }) {
                    Text("Dispensar")
                }
            }
            "in_progress" -> {
                // Estado 2: Partida Aceita / Em Andamento
                Text("Partida em Andamento")
            }
            else -> {
                Text("Status: ${match?.status ?: "Carregando..."}")
            }
        }
    }
}
