package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.ui.ApitoViewModel
import com.example.ui.components.PaymentStatusModal
import com.example.data.abacatepay.PaymentRetryPolicy
import com.example.ui.theme.*

@Composable
fun PaymentScreen(
    matchId: String,
    viewModel: ApitoViewModel,
    onBack: () -> Unit,
    onPaymentSuccess: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val allMatches by viewModel.allMatches.collectAsState()
    val isCreatingBilling by viewModel.isCreatingBilling.collectAsState()
    val billingError by viewModel.billingErrorMessage.collectAsState()
    val match = allMatches.firstOrNull { it.id == matchId }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var currentPaymentStatus by remember { mutableStateOf(match?.status ?: "PENDING") }
    var showPaymentModal by remember { mutableStateOf(false) }
    var copiedState by remember { mutableStateOf(false) }
    var automaticAttemptStarted by remember(matchId) { mutableStateOf(false) }

    // Só faz uma tentativa automática. Falhas posteriores exigem ação explícita do usuário;
    // isso evita loop de cobranças se o provedor estiver indisponível.
    LaunchedEffect(matchId, match?.abacateBillingId, match?.abacateStatus) {
        if (!automaticAttemptStarted && match != null
            && PaymentRetryPolicy.canCreateBilling(match.abacateStatus, match.abacateBillingId)
            && match.status in listOf("awaiting_payment", "pendente")
            && !isCreatingBilling) {
            automaticAttemptStarted = true
            viewModel.createAbacatePayBilling(matchId)
        }
    }

    // Real-time synchronization: só exibe sucesso após a confirmação persistida pelo webhook.
    LaunchedEffect(match?.status, match?.abacateStatus) {
        if (match != null) {
            currentPaymentStatus = match.abacateStatus ?: match.status
            if (match.abacateStatus.equals("PAID", ignoreCase = true) || match.status.equals("PAID", ignoreCase = true)) {
                showPaymentModal = true
            }
        }
    }

    val billingId = match?.abacateBillingId ?: "Aguardando geração..."
    val pixCode = match?.pixBrCode.orEmpty()
    val totalPrice = match?.price ?: 0.0
    val qrData = match?.pixBrCodeBase64.orEmpty().substringAfter("base64,", match?.pixBrCodeBase64.orEmpty())
    val qrBitmap = remember(qrData) {
        runCatching {
            if (qrData.isBlank()) null else {
                val bytes = Base64.decode(qrData, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ApitoBackground)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Header
            Surface(
                color = ApitoSurface,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Voltar",
                                tint = ApitoTextPrimary
                            )
                        }
                        Text(
                            text = "Pagamento E Checkout",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = ApitoTextPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ApitoSurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Person, null, tint = ApitoGreen, modifier = Modifier.size(20.dp))
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Sub-header & Gateway Credentials
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Pagamento via Abacate Pay",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = ApitoTextPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ApitoGreen)
                            )
                            Text(
                                text = "Cobrança PIX",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = ApitoGreen
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(ApitoSurfaceElevated)
                            .border(1.dp, ApitoBorder, RoundedCornerShape(20.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("🥑", fontSize = 13.sp)
                            Text(
                                text = "AbacatePay",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ApitoGreen
                            )
                        }
                    }
                }

                // Radar Wait Hero Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, ApitoBorder, RoundedCornerShape(20.dp)),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Concentric Radar / Sonar Rings
                        Box(
                            modifier = Modifier
                                .size(96.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(CircleShape)
                                    .background(ApitoGold.copy(alpha = 0.15f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(ApitoSurface)
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(ApitoSurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCode,
                                    contentDescription = null,
                                    tint = ApitoGold,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Aguardando Pagamento",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = ApitoTextPrimary
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "A cobrança PIX é criada pela AbacatePay. A partida só fica disponível após a confirmação autenticada do provedor. Custódia, reembolso e repasse ao árbitro ainda não estão habilitados.",
                            fontSize = 12.sp,
                            color = ApitoTextSecondary,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Webhook listener chip
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(ApitoBackground)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(ApitoGreen)
                                )
                                Text(
                                    text = "Confirmação de pagamento via webhook AbacatePay",
                                    fontSize = 11.sp,
                                    color = ApitoTextPrimary
                                )
                            }
                        }
                    }
                }

                // Match & Billing Summary Details Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, ApitoBorder, RoundedCornerShape(20.dp)),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = "Total a pagar",
                                fontSize = 14.sp,
                                color = ApitoTextSecondary
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "R$ ",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ApitoGold
                                )
                                Text(
                                    text = "${String.format(java.util.Locale("pt", "BR"), "%.2f", totalPrice)}",
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Black,
                                    color = ApitoGold
                                )
                            }
                        }

                        HorizontalDivider(color = ApitoBorder)

                        // Match Specs Grid
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.SportsSoccer, null, tint = ApitoGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Partida", fontSize = 13.sp, color = ApitoTextSecondary)
                                }
                                Text(
                                    text = "${match?.modality?.uppercase() ?: "CAMPO"} • ${match?.location?.take(22) ?: "Arena Soccer Club"}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ApitoTextPrimary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Sports, null, tint = ApitoGold, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Árbitro", fontSize = 13.sp, color = ApitoTextSecondary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(ApitoGold)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = match?.refereeName ?: "Aguardando Árbitro",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ApitoGold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Event, null, tint = ApitoTextSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Data & Horário", fontSize = 13.sp, color = ApitoTextSecondary)
                                }
                                Text(
                                    text = "${match?.date ?: "Aguardando dados"} às ${match?.time ?: "--:--"}",
                                    fontSize = 12.sp,
                                    color = ApitoTextPrimary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Tag, null, tint = ApitoTextSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cobrança ID", fontSize = 13.sp, color = ApitoTextSecondary)
                                }
                                Surface(
                                    color = ApitoBackground,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = billingId,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = ApitoGreen,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (!match?.billingExpiresAt.isNullOrBlank()) {
                            Text("PIX válido até: ${match?.billingExpiresAt}", color = ApitoTextSecondary, fontSize = 11.sp)
                        }
                    }
                }

                if (isCreatingBilling) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(color = ApitoGreen, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Criando cobrança PIX segura no servidor...", color = ApitoTextSecondary, fontSize = 12.sp)
                    }
                }
                if (!billingError.isNullOrBlank()) {
                    val billingState = match?.abacateStatus?.uppercase()
                    val retryIsSafe = PaymentRetryPolicy.canManuallyRetry(match?.abacateStatus, match?.abacateBillingId)
                    val needsReconciliation = billingState == "CREATING" || billingState == "RECONCILIATION_REQUIRED"
                    Card(colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (needsReconciliation) "Cobrança em verificação" else "Não foi possível gerar o PIX",
                                color = ApitoRed,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (needsReconciliation)
                                    "A solicitação pode ter chegado ao provedor. Não gere outro PIX. Aguarde a conciliação ou procure o suporte."
                                else billingError.orEmpty(),
                                color = ApitoTextSecondary,
                                fontSize = 12.sp
                            )
                            if (retryIsSafe) {
                                Button(onClick = { viewModel.createAbacatePayBilling(matchId) }, enabled = !isCreatingBilling) {
                                    Text("Tentar novamente")
                                }
                            }
                        }
                    }
                }

                // Pix Copia e Cola Card Block
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, ApitoBorder, RoundedCornerShape(20.dp)),
                    colors = CardDefaults.cardColors(containerColor = ApitoSurfaceElevated)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "QR Code PIX oficial da cobrança",
                                modifier = Modifier.fillMaxWidth().height(210.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = ApitoBackground,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = if (pixCode.isBlank()) "O código PIX real será exibido após a criação da cobrança no servidor." else pixCode,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = ApitoTextSecondary,
                                modifier = Modifier.padding(12.dp),
                                maxLines = 5
                            )
                        }

                        Button(
                            enabled = pixCode.isNotBlank(),
                            onClick = {
                                clipboardManager.setText(AnnotatedString(pixCode))
                                copiedState = true
                                Toast.makeText(context, "Código PIX copiado.", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (copiedState) ApitoGreen else ApitoSurface,
                                contentColor = if (copiedState) ApitoBackground else ApitoGreen
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = if (copiedState) Icons.Filled.CheckCircle else Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (copiedState) "Código Copiado com Sucesso!" else "Copiar Código PIX",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Security & Escrow Footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = ApitoGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "A confirmação depende do webhook autenticado do provedor. Reembolsos automáticos ainda não estão integrados.",
                        fontSize = 11.sp,
                        color = ApitoTextSecondary,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Manual Sync / Refresh
                OutlinedButton(
                    onClick = {
                        viewModel.checkAbacateBillingStatus(matchId, billingId) { status ->
                            if (status.equals("PAID", ignoreCase = true)) {
                                Toast.makeText(context, "Pagamento confirmado com sucesso!", Toast.LENGTH_SHORT).show()
                                showPaymentModal = true
                            } else {
                                Toast.makeText(context, "Pagamento ainda pendente de confirmação via PIX.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ApitoBorder)
                ) {
                    Icon(imageVector = Icons.Filled.Refresh, contentDescription = null, tint = ApitoGold, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Verificar Pagamento / Atualizar Status", color = ApitoGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // PaymentStatusModal Overlay when waiting or paid
        if (showPaymentModal) {
            PaymentStatusModal(
                matchId = matchId,
                matchStatus = currentPaymentStatus,
                onSuccessConfirmed = {
                    showPaymentModal = false
                    onPaymentSuccess(matchId)
                },
                onDismiss = {
                    showPaymentModal = false
                }
            )
        }
    }
}
