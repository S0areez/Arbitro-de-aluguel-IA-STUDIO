package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ApitoBackground
import com.example.ui.theme.ApitoCyan
import com.example.ui.theme.ApitoGold
import com.example.ui.theme.ApitoGreen
import com.example.ui.theme.ApitoSurface
import com.example.ui.theme.ApitoTextPrimary
import com.example.ui.theme.ApitoTextSecondary
import kotlinx.coroutines.delay

@Composable
fun PaymentStatusModal(
    matchId: String,
    matchStatus: String,
    onSuccessConfirmed: () -> Unit,
    onDismiss: () -> Unit
) {
    val isPaid = matchStatus.equals("PAID", ignoreCase = true)

    // Automatically trigger success callback after short celebratory pause ONLY if officially paid
    LaunchedEffect(isPaid) {
        if (isPaid) {
            delay(1200)
            onSuccessConfirmed()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.75f)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, if (isPaid) ApitoGreen.copy(alpha = 0.5f) else ApitoGold.copy(alpha = 0.4f), RoundedCornerShape(24.dp)),
            colors = CardDefaults.cardColors(containerColor = ApitoSurface),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Animated Icon / Indicator
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            if (isPaid) ApitoGreen.copy(alpha = 0.15f) else ApitoGold.copy(alpha = 0.15f)
                        )
                        .border(
                            width = 2.dp,
                            color = if (isPaid) ApitoGreen else ApitoGold,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPaid) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Sucesso",
                            tint = ApitoGreen,
                            modifier = Modifier.size(40.dp)
                        )
                    } else {
                        CircularProgressIndicator(
                            color = ApitoGold,
                            strokeWidth = 3.5.dp,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                // Title
                Text(
                    text = if (isPaid) "Pagamento Confirmado! 🎉" else "Aguardando Webhook...",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isPaid) ApitoGreen else ApitoTextPrimary,
                    textAlign = TextAlign.Center
                )

                // Subtitle / Description
                Text(
                    text = if (isPaid)
                        "O Abacate Pay confirmou o pagamento via Webhook. Partida liberada para o árbitro!"
                    else
                        "Aguardando a confirmação do pagamento e do webhook do Supabase em tempo real. Realize o PIX no checkout.",
                    fontSize = 13.sp,
                    color = ApitoTextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Actions
                if (isPaid) {
                    Button(
                        onClick = onSuccessConfirmed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ApitoGreen,
                            contentColor = ApitoBackground
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Acessar Partida e Rastreio",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ApitoTextSecondary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Fechar / Pagar Depois",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
