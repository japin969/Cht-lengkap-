package com.jayra.app.ui.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun ReactionSaluranScreen(
    onBack: () -> Unit,
    viewModel: ReactionSaluranViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var linkSaluran by remember { mutableStateOf("") }
    var emojiInput by remember { mutableStateOf("") }
    val isLoading = uiState is ReactionSaluranUiState.Loading

    LaunchedEffect(uiState) {
        when (val state = uiState) {
            is ReactionSaluranUiState.Success -> {
                snackbarHostState.showSnackbar(state.message)
                viewModel.consumeResult()
            }
            is ReactionSaluranUiState.Error -> {
                snackbarHostState.showSnackbar(state.message)
                viewModel.consumeResult()
            }
            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E11))
            .statusBarsPadding()
            .padding(horizontal = 22.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Kembali",
                    tint = Color.White
                )
            }
            Text(
                text = "Reaction Saluran",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = "Kirim reaction ke saluran WhatsApp dengan satu kali submit.",
            fontSize = 14.5.sp,
            color = Color(0xFF8E8E93)
        )

        Spacer(modifier = Modifier.height(24.dp))
        Text(text = "Link Saluran WA", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = linkSaluran,
            onValueChange = { linkSaluran = it },
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "https://whatsapp.com/channel/…", color = Color(0xFF6E6E73)) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                disabledTextColor = Color(0xFF8E8E93),
                focusedBorderColor = Color(0xFF0A84FF),
                unfocusedBorderColor = Color(0xFF2C2C2E),
                focusedContainerColor = Color(0xFF1C1C1E),
                unfocusedContainerColor = Color(0xFF1C1C1E),
                disabledContainerColor = Color(0xFF1C1C1E)
            ),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(18.dp))
        Text(text = "Emoji", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = emojiInput,
            onValueChange = { emojiInput = it },
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "❤️, 👍, 🔥", color = Color(0xFF6E6E73)) },
            supportingText = { Text(text = "Satu emoji atau beberapa emoji dipisah koma.", color = Color(0xFF6E6E73)) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                disabledTextColor = Color(0xFF8E8E93),
                focusedBorderColor = Color(0xFF0A84FF),
                unfocusedBorderColor = Color(0xFF2C2C2E),
                focusedContainerColor = Color(0xFF1C1C1E),
                unfocusedContainerColor = Color(0xFF1C1C1E),
                disabledContainerColor = Color(0xFF1C1C1E)
            ),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(26.dp))
        Button(
            onClick = { viewModel.submit(linkSaluran, emojiInput) },
            enabled = !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF0A84FF),
                contentColor = Color.White,
                disabledContainerColor = Color(0xFF2C2C2E),
                disabledContentColor = Color(0xFF8E8E93)
            )
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.size(10.dp))
                Text(text = "Mengirim…", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Text(text = "Submit Reaction", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        val status = uiState
        if (status is ReactionSaluranUiState.Success || status is ReactionSaluranUiState.Error) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = when (status) {
                    is ReactionSaluranUiState.Success -> status.message
                    is ReactionSaluranUiState.Error -> status.message
                    else -> ""
                },
                fontSize = 14.sp,
                color = if (status is ReactionSaluranUiState.Success) Color(0xFF30D158) else Color(0xFFFF453A)
            )
        }

        Spacer(modifier = Modifier.weight(1f))
        SnackbarHost(hostState = snackbarHostState)
        Spacer(modifier = Modifier.height(12.dp))
    }
}
