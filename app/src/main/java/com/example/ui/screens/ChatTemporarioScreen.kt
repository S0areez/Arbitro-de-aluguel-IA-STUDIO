package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.ApitoViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatTemporarioScreen(
    matchId: String,
    viewModel: ApitoViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val currentProfile by viewModel.currentProfile.collectAsState()
    val allMatches by viewModel.allMatches.collectAsState()
    val messagesByMatch by viewModel.chatMessages.collectAsState()
    var messageText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }

    val match = allMatches.firstOrNull { it.id == matchId }
    val isContractor = currentProfile?.role == "contratante"
    val otherName = if (isContractor) match?.refereeName else match?.contractorName
    val otherRole = if (isContractor) "Árbitro" else "Contratante"
    val messages = messagesByMatch[matchId].orEmpty()

    LaunchedEffect(matchId) {
        viewModel.refreshChatMessages(matchId)
        while (true) {
            delay(4_000)
            viewModel.refreshChatMessages(matchId)
        }
    }

    val quickChips = listOf("Estou no portão", "Chego em 5 minutos", "Onde você está?", "Uniforme verificado!")

    fun send(body: String) {
        if (body.isBlank() || isSending) return
        isSending = true
        viewModel.sendChatMessage(matchId, body) { success, message ->
            isSending = false
            if (!success) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        containerColor = ApitoBackground,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(ApitoGreen.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = otherName.orEmpty().take(2).ifBlank { "AP" }.uppercase(),
                                    color = ApitoGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = otherName?.takeIf { it.isNotBlank() } ?: "Participante da partida",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ApitoTextPrimary
                                )
                                Text("Chat da partida • $otherRole", fontSize = 11.sp, color = ApitoGold)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = ApitoTextPrimary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = ApitoSurface)
                )
                Surface(modifier = Modifier.fillMaxWidth(), color = ApitoSurfaceElevated) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = ApitoGold, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Converse somente sobre esta partida. O chat é sincronizado com o Supabase; não há custódia ou repasse financeiro nesta versão.",
                            fontSize = 11.sp,
                            color = ApitoTextSecondary,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().background(ApitoSurface).padding(8.dp)) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(quickChips) { chip ->
                        OutlinedButton(
                            onClick = { send(chip) },
                            enabled = !isSending,
                            shape = RoundedCornerShape(16.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, ApitoBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ApitoCyan),
                            modifier = Modifier.height(32.dp)
                        ) { Text(chip, fontSize = 11.sp) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = messageText,
                        onValueChange = { if (it.length <= 2000) messageText = it },
                        placeholder = { Text("Digite sua mensagem...", color = ApitoTextMuted, fontSize = 14.sp) },
                        modifier = Modifier.weight(1f).height(56.dp).testTag("chat_input"),
                        shape = RoundedCornerShape(26.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ApitoGreen,
                            unfocusedBorderColor = ApitoBorder,
                            focusedContainerColor = ApitoBackground,
                            unfocusedContainerColor = ApitoBackground,
                            focusedTextColor = ApitoTextPrimary,
                            unfocusedTextColor = ApitoTextPrimary
                        ),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            val body = messageText.trim()
                            if (body.isNotEmpty()) {
                                send(body)
                                messageText = ""
                            }
                        },
                        enabled = messageText.isNotBlank() && !isSending,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(ApitoGreen).testTag("send_chat_button")
                    ) {
                        if (isSending) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ApitoBackground)
                        else Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar", tint = ApitoBackground, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    ) { innerPadding ->
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Nenhuma mensagem nesta partida. Envie uma mensagem para iniciar a conversa.", color = ApitoTextMuted, fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
                items(messages, key = { it.id ?: "${it.sender_id}-${it.created_at}" }) { message ->
                    val isMe = message.sender_id == currentProfile?.id
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                    ) {
                        if (!isMe) {
                            Text(otherName ?: otherRole, fontSize = 10.sp, color = ApitoTextMuted, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                        }
                        Box(
                            modifier = Modifier
                                .widthIn(max = 280.dp)
                                .clip(RoundedCornerShape(
                                    topStart = 16.dp,
                                    topEnd = 16.dp,
                                    bottomStart = if (isMe) 16.dp else 4.dp,
                                    bottomEnd = if (isMe) 4.dp else 16.dp
                                ))
                                .background(if (isMe) ApitoGreen else ApitoSurfaceElevated)
                                .padding(12.dp)
                        ) {
                            Column {
                                Text(message.body, fontSize = 14.sp, color = if (isMe) ApitoBackground else ApitoTextPrimary)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    message.created_at?.substringAfter('T')?.take(5).orEmpty(),
                                    fontSize = 9.sp,
                                    color = if (isMe) ApitoBackground.copy(alpha = 0.7f) else ApitoTextMuted,
                                    modifier = Modifier.align(Alignment.End)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
