package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Stadium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.ApitoViewModel
import com.example.ui.theme.ApitoBackground
import com.example.ui.theme.ApitoCyan
import com.example.ui.theme.ApitoGold
import com.example.ui.theme.ApitoGreen
import com.example.ui.theme.ApitoRed
import com.example.ui.theme.ApitoSurface
import com.example.ui.theme.ApitoSurfaceElevated
import com.example.ui.theme.ApitoTextMuted
import com.example.ui.theme.ApitoTextPrimary
import com.example.ui.theme.ApitoTextSecondary

@Composable
fun IncomingMatchAlertOverlay(
    viewModel: ApitoViewModel,
    onNavigateToMatch: (String) -> Unit
) {
    val incomingOffer by viewModel.currentIncomingOffer.collectAsState()
    val countdown by viewModel.incomingOfferCountdown.collectAsState()
    val isAvailable by viewModel.isRefereeAvailable.collectAsState()

    if (incomingOffer != null && isAvailable) {
        val offer = incomingOffer!!

        Dialog(
            onDismissRequest = { viewModel.dismissCurrentIncomingOffer() },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)
        ) {
            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(24.dp, RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp))
                        .border(2.dp, ApitoGreen.copy(alpha = 0.9f), RoundedCornerShape(24.dp))
                        .testTag("incoming_match_modal"),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Header with Dispatch Badge & Live Countdown Timer
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(ApitoGreen.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.NotificationsActive,
                                        contentDescription = null,
                                        tint = ApitoGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "CHAMADO • FASTEST FINGER",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        color = ApitoGreen,
                                        letterSpacing = 1.sp
                                    )
                                    Text(
                                        text = "Decisão Rápida em Campo",
                                        fontSize = 12.sp,
                                        color = ApitoTextSecondary
                                    )
                                }
                            }

                            // Circular Countdown Timer
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    progress = { countdown / 30f },
                                    modifier = Modifier.size(42.dp),
                                    color = if (countdown > 10) ApitoGreen else ApitoRed,
                                    trackColor = ApitoSurfaceElevated,
                                    strokeWidth = 4.dp
                                )
                                Text(
                                    text = "$countdown",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = ApitoTextPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // ==========================================
                        // CRITICAL METRICS HIGHLIGHT GRID (Material 3)
                        // ==========================================
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 1. VALOR LÍQUIDO / TOTAL (Hero Metric)
                            Card(
                                modifier = Modifier.weight(1.2f),
                                colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "VALOR LÍQUIDO",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ApitoGreen,
                                        letterSpacing = 0.5.sp
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "R$ ${String.format("%.2f", offer.price)}",
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Black,
                                        color = ApitoGreen
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.FlashOn, null, tint = ApitoGold, modifier = Modifier.size(10.dp))
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(text = "Dínamo Ativo", fontSize = 9.sp, color = ApitoGold, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            // 2. DISTÂNCIA ATÉ A ARENA
                            Card(
                                modifier = Modifier.weight(0.9f),
                                colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "DISTÂNCIA",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ApitoCyan,
                                        letterSpacing = 0.5.sp
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "3.8 km",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Black,
                                        color = ApitoCyan
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.DirectionsRun, null, tint = ApitoTextSecondary, modifier = Modifier.size(10.dp))
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(text = "~ 11 min", fontSize = 9.sp, color = ApitoTextSecondary)
                                    }
                                }
                            }

                            // 3. HORÁRIO DA PARTIDA
                            Card(
                                modifier = Modifier.weight(0.9f),
                                colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "HORÁRIO",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ApitoGold,
                                        letterSpacing = 0.5.sp
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = offer.time,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Black,
                                        color = ApitoGold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = offer.date.takeLast(5),
                                        fontSize = 9.sp,
                                        color = ApitoTextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // ==========================================
                        // LOCATION & ARENA INFO CARD
                        // ==========================================
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ApitoBackground)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Stadium, contentDescription = null, tint = ApitoCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = offer.location,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ApitoTextPrimary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ApitoSurfaceElevated)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.SportsSoccer, contentDescription = null, tint = ApitoCyan, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(offer.modality.uppercase(), fontSize = 10.sp, color = ApitoCyan, fontWeight = FontWeight.Bold)
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ApitoSurfaceElevated)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.AccessTime, contentDescription = null, tint = ApitoGold, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("${offer.duration}h de Partida", fontSize = 10.sp, color = ApitoGold, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // ==========================================
                        // ACTION BUTTONS (Accept / Decline)
                        // ==========================================
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.dismissCurrentIncomingOffer() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("decline_match_button"),
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ApitoRed.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null, tint = ApitoRed, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pular", color = ApitoRed, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            Button(
                                onClick = {
                                    viewModel.acceptIncomingOffer { matchId ->
                                        onNavigateToMatch(matchId)
                                    }
                                },
                                modifier = Modifier
                                    .weight(2f)
                                    .height(52.dp)
                                    .testTag("accept_match_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ApitoGreen,
                                    contentColor = ApitoBackground
                                )
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ACEITAR PARTIDA", fontWeight = FontWeight.Black, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
