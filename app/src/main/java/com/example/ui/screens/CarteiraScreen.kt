package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

private fun formatBrl(value: Double): String =
    NumberFormat.getCurrencyInstance(Locale("pt", "BR")).format(value)

/**
 * Carteira lendo o saldo real do Supabase (balance/pending_balance).
 *
 * Causa raiz da validação ao vivo de 2026-12-09: a tela exibia uma
 * mensagem fixa de "Financeiro ainda não habilitado" sem ler nada — mas
 * o banco já tinha, para o árbitro da partida de teste, balance 0.00 e
 * pending_balance 115.00 (a custódia foi liberada pelo trigger da
 * migration 4 ao finalizar a partida). O dinheiro estava lá; só a tela
 * não mostrava.
 *
 * Honestidade: pending_balance é valor liberado da custódia, mas o saque
 * via PIX ainda não está implementado — ele aparece como "a receber",
 * não como dinheiro sacável. Nenhum valor é inventado: sem carteira no
 * banco, a tela mostra R$ 0,00 e explica o motivo.
 */
@Composable
fun CarteiraScreen(
    viewModel: com.example.ui.ApitoViewModel,
    modifier: Modifier = Modifier
) {
    val wallet by viewModel.wallet.collectAsState()
    val loading by viewModel.walletLoading.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.refreshWallet()
    }

    Column(
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Carteira e repasses", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            IconButton(onClick = { viewModel.refreshWallet() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Atualizar saldo")
            }
        }

        if (loading && wallet == null) {
            CircularProgressIndicator()
            Text("Carregando saldo...", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }

        val balance = wallet?.balance ?: 0.0
        val pending = wallet?.pending_balance ?: 0.0

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null)
                Text("Saldo disponível", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    formatBrl(balance),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black
                )
                Text(
                    "Valor já liberado na sua carteira.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("A receber (custódia liberada)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    formatBrl(pending),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black
                )
                Text(
                    "Valores de partidas finalizadas, liberados da custódia para você. " +
                        "O saque via PIX ainda não está implementado: este valor fica aqui como \"a receber\" " +
                        "até o saque ser habilitado — não é dinheiro já sacável.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        if (wallet == null) {
            Text(
                "Nenhuma carteira encontrada no servidor ainda. O saldo aparece aqui " +
                    "após a primeira partida paga e finalizada — a custódia é liberada " +
                    "automaticamente ao finalizar a partida.",
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            Text(
                "Os valores acima são os saldos reais da sua carteira no servidor. " +
                    "O pagamento da contratação é criado pela AbacatePay e a custódia é " +
                    "liberada ao finalizar a partida.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Spacer(Modifier.height(8.dp))
        Button(onClick = { viewModel.refreshWallet() }) {
            Text("Atualizar saldo")
        }
    }
}
