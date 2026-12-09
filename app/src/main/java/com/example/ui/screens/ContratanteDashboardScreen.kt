package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.ui.theme.ApitoSurfaceVariant
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.ApitoViewModel
import com.example.ui.components.ApitoHeader
import com.example.ui.components.CriarPartidaModal
import com.example.ui.components.MatchItemCard
import com.example.ui.theme.ApitoBackground
import com.example.ui.theme.ApitoBorder
import com.example.ui.theme.ApitoCyan
import com.example.ui.theme.ApitoGold
import com.example.ui.theme.ApitoGreen
import com.example.ui.theme.ApitoSurface
import com.example.ui.theme.ApitoSurfaceElevated
import com.example.ui.theme.ApitoTextMuted
import com.example.ui.theme.ApitoTextPrimary
import com.example.ui.theme.ApitoTextSecondary

@Composable
fun ContratanteDashboardScreen(
    viewModel: ApitoViewModel,
    onNavigateToReferee: (String) -> Unit,
    onNavigateToMatch: (String) -> Unit,
    onNavigateToPayment: (String) -> Unit,
    onNavigateToLeague: () -> Unit,
    onNavigateToChat: (String) -> Unit = {},
    // Histórico de partidas (tela "Minhas Partidas"). Antes o card
    // "Histórico & NF" só exibia um Toast e não abria nada.
    onNavigateToPartidas: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentProfile by viewModel.currentProfile.collectAsState()
    val allMatches by viewModel.allMatches.collectAsState()
    val referees by viewModel.referees.collectAsState()

    val contractorMatches = allMatches.filter {
        it.status != "cancelada"
    }.sortedByDescending { it.createdAt }

    val upcomingMatches = contractorMatches.filter { it.status != "finalizada" }
    val pendingPaymentMatch = upcomingMatches.firstOrNull { it.status == "awaiting_payment" || it.status == "pending_payment" }
    val activeMatch = upcomingMatches.firstOrNull { it.status != "awaiting_payment" && it.status != "pending_payment" && (it.status == "a_caminho" || it.status == "em_andamento" || it.status == "aceita") }
    val context = LocalContext.current
    var showCriarPartidaModal by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ApitoBackground)
    ) {
        ApitoHeader(
            title = "Apito",
            subtitle = null,
            currentRole = "contratante"
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Greeting Banner
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Olá, ${currentProfile?.fullName?.split(" ")?.firstOrNull() ?: "Carlos"}!",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black,
                                color = ApitoTextPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ApitoGreen)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Organizador • ${upcomingMatches.size} partidas ativas este mês",
                            fontSize = 12.sp,
                            color = ApitoTextSecondary
                        )
                    }

                    // Contratante Pro Badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(ApitoGreen.copy(alpha = 0.15f))
                            .border(1.dp, ApitoGreen.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Filled.Verified, null, tint = ApitoGreen, modifier = Modifier.size(14.dp))
                            Text(
                                text = "CONTRATANTE PRO",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = ApitoGreen
                            )
                        }
                    }
                }
            }

            // Hero Banner (Precisa de árbitro hoje...)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { showCriarPartidaModal = true }
                        .testTag("create_match_banner"),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(ApitoSurfaceElevated, ApitoSurface)
                                )
                            )
                            .border(1.dp, ApitoBorder, RoundedCornerShape(24.dp))
                            .padding(20.dp)
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ApitoGreen.copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.FlashOn, null, tint = ApitoGreen, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = "DESPACHO IMEDIATO",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ApitoGreen
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = "Precisa de árbitro para hoje\nou fim de semana?",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                                color = ApitoTextPrimary,
                                lineHeight = 26.sp
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "Encontre árbitros federados e avaliados em minutos com taxa fixa e garantia esportiva.",
                                fontSize = 12.sp,
                                color = ApitoTextSecondary,
                                lineHeight = 16.sp
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Button(
                                onClick = { showCriarPartidaModal = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("open_create_match_modal_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ApitoGreen,
                                    contentColor = ApitoBackground
                                )
                            ) {
                                Icon(Icons.Filled.SportsSoccer, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Criar Nova Partida",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Próxima Escalação (Live Escalation Card if active match exists)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Próxima Escalação",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = ApitoTextPrimary
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ApitoGreen.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(text = "AO VIVO", fontSize = 9.sp, fontWeight = FontWeight.Black, color = ApitoGreen)
                        }
                    }

                    TextButton(onClick = { showCriarPartidaModal = true }) {
                        Text(
                            text = "Ver todas (${upcomingMatches.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ApitoCyan
                        )
                    }
                }
            }

            if (pendingPaymentMatch != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onNavigateToPayment(pendingPaymentMatch.id) }
                            .border(1.dp, ApitoGold.copy(alpha = 0.8f), RoundedCornerShape(20.dp)),
                        colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(ApitoGold.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.FlashOn, null, tint = ApitoGold, modifier = Modifier.size(20.dp))
                                    }
                                    Column {
                                        Text(text = "AGUARDANDO PAGAMENTO PIX", fontSize = 11.sp, fontWeight = FontWeight.Black, color = ApitoGold)
                                        Text(text = "Efetue o pagamento para despachar o árbitro", fontSize = 12.sp, color = ApitoTextPrimary)
                                    }
                                }
                                Text(
                                    text = "R$ ${pendingPaymentMatch.price.toInt()}",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = ApitoGold
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { onNavigateToPayment(pendingPaymentMatch.id) },
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ApitoGold, contentColor = ApitoBackground)
                            ) {
                                Text("EFETUAR PAGAMENTO PIX AGORA", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            if (activeMatch != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onNavigateToMatch(activeMatch.id) }
                            .border(1.dp, ApitoBorder, RoundedCornerShape(20.dp)),
                        colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(ApitoSurfaceElevated)
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(text = "🕒 ${activeMatch.date}, ${activeMatch.time}", fontSize = 11.sp, color = ApitoTextSecondary, fontWeight = FontWeight.Medium)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(ApitoSurfaceElevated)
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(text = activeMatch.modality.replace("_", " ").uppercase(), fontSize = 11.sp, color = ApitoGold, fontWeight = FontWeight.Bold)
                                    }
                                }

                                Text(
                                    text = "R$ ${activeMatch.price.toInt()}",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = ApitoGold
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = activeMatch.location,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = ApitoTextPrimary
                            )
                            Text(
                                text = "Endereço principal da praça esportiva.",
                                fontSize = 11.sp,
                                color = ApitoTextMuted
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(ApitoBorder))

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(ApitoGold.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = activeMatch.refereeName.take(2).uppercase(), color = ApitoGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                    Column {
                                        Text(text = activeMatch.refereeName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ApitoTextPrimary)
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(ApitoGreen))
                                            Text(text = "A caminho • Chegada em ~12 min", fontSize = 11.sp, color = ApitoGreen)
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IconButton(
                                        onClick = { Toast.makeText(context, "Ligando para o árbitro...", Toast.LENGTH_SHORT).show() },
                                        modifier = Modifier.size(36.dp).clip(CircleShape).background(ApitoSurfaceElevated)
                                    ) {
                                        Icon(Icons.Filled.Phone, null, tint = ApitoCyan, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onNavigateToMatch(activeMatch.id) },
                                        modifier = Modifier.size(36.dp).clip(CircleShape).background(ApitoSurfaceElevated)
                                    ) {
                                        Icon(Icons.Filled.Chat, null, tint = ApitoGold, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Dispatch Status Stepper
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Status do Despacho", fontSize = 11.sp, color = ApitoTextMuted)
                                    Text("Em trânsito", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ApitoGreen)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ApitoGreen))
                                    Box(modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ApitoGreen))
                                    Box(modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ApitoGreen))
                                    Box(modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ApitoSurfaceVariant))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Solicitado", fontSize = 9.sp, color = ApitoTextMuted)
                                    Text("Confirmado", fontSize = 9.sp, color = ApitoTextMuted)
                                    Text("No trajeto", fontSize = 9.sp, color = ApitoGreen, fontWeight = FontWeight.Bold)
                                    Text("No campo", fontSize = 9.sp, color = ApitoTextMuted)
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .border(1.dp, ApitoBorder, RoundedCornerShape(20.dp)),
                        colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Nenhuma escalação ativa no momento", fontSize = 13.sp, color = ApitoTextSecondary)
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(onClick = { showCriarPartidaModal = true }) {
                                Text("Criar primeira partida agora ⚡", color = ApitoGold, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Ações Rápidas (3 columns grid)
            item {
                Text(
                    text = "Ações Rápidas",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = ApitoTextPrimary
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Card 1
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onNavigateToLeague() }
                            .border(1.dp, ApitoBorder, RoundedCornerShape(16.dp)),
                        colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ApitoSurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.EmojiEvents, null, tint = ApitoGold, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(text = "Gestão de Ligas", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApitoTextPrimary)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = "Tabelas / CSV", fontSize = 10.sp, color = ApitoTextMuted)
                        }
                    }

                    // Card 2 (criação de partida). Antes o título era
                    // "Radar Automático", mas o toque só abria o formulário
                    // de nova partida — não existe tela de radar para o
                    // contratante neste app. Título ajustado ao que o card
                    // realmente faz.
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showCriarPartidaModal = true }
                            .border(1.dp, ApitoBorder, RoundedCornerShape(16.dp)),
                        colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ApitoSurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.FlashOn, null, tint = ApitoGreen, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(text = "Nova Partida", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApitoTextPrimary)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = "Publicar em 30s", fontSize = 10.sp, color = ApitoTextMuted)
                        }
                    }

                    // Card 3 (histórico). Antes só exibia um Toast
                    // ("Histórico e extratos PIX Abacate Pay") e não abria
                    // nenhuma tela. Agora abre "Minhas Partidas" (histórico
                    // de partidas). Nota fiscal (NF) ainda não tem tela.
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onNavigateToPartidas() }
                            .border(1.dp, ApitoBorder, RoundedCornerShape(16.dp)),
                        colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ApitoSurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.ReceiptLong, null, tint = ApitoGreen, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(text = "Histórico & NF", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApitoTextPrimary)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = "Extratos PIX", fontSize = 10.sp, color = ApitoTextMuted)
                        }
                    }
                }
            }

            // Organiza campeonatos inteiros banner
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, ApitoBorder, RoundedCornerShape(16.dp)),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ApitoGold.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.EmojiEvents, null, tint = ApitoGold, modifier = Modifier.size(24.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Organiza campeonatos inteiros?", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ApitoTextPrimary)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = "Escale 10+ rodadas com 1 clique.", fontSize = 11.sp, color = ApitoTextSecondary)
                        }
                        Button(
                            onClick = { onNavigateToLeague() },
                            colors = ButtonDefaults.buttonColors(containerColor = ApitoSurfaceElevated, contentColor = ApitoTextPrimary),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Importar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Aviso transparente sobre o escopo financeiro disponível
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, ApitoBorder, RoundedCornerShape(16.dp)),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ApitoGreen.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Lock, null, tint = ApitoGreen, modifier = Modifier.size(24.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(text = "Pagamento PIX via AbacatePay", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ApitoTextPrimary)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(ApitoSurfaceElevated)
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(text = "Abacate Pay", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = ApitoGreen)
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "A cobrança PIX pode ser confirmada pelo provedor. Custódia, reembolso e repasse ao árbitro ainda não estão disponíveis.",
                                fontSize = 11.sp,
                                color = ApitoTextSecondary,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }

            // Extra bottom spacing
            item {
                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        if (showCriarPartidaModal) {
            CriarPartidaModal(
                viewModel = viewModel,
                onDismiss = { showCriarPartidaModal = false },
                onCreated = { matchId ->
                    showCriarPartidaModal = false
                    onNavigateToPayment(matchId)
                }
            )
        }
    }
}

