package com.jayra.app.ui.hub

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun HubHomeScreen(onOpenCategory: (String) -> Unit, viewModel: HubHomeViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsState()

    Box(modifier = Modifier.fillMaxSize()) {
        WaterSurfaceBackground(modifier = Modifier.fillMaxSize())

        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(modifier = Modifier.height(44.dp))
            Text(text = "Hub", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2B2B2BL))
            Spacer(modifier = Modifier.height(28.dp))

            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFFD48BA0L))
                }
            } else {
                uiState.categories.forEach { category ->
                    WaterGlassCard(onClick = { onOpenCategory(category.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CategoryThumb(category = category)
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text(text = category.title, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = Color(0xFF262626L))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(text = category.countLabel, fontSize = 16.sp, color = Color(0xFF6E6E6EL))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                }
                Spacer(modifier = Modifier.height(90.dp))
            }
        }
    }
}

@Composable
private fun CategoryThumb(category: HubCategory) {
    Box(
        modifier = Modifier.size(76.dp).clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(category.startColor), Color(category.endColor))))
            .border(1.dp, Color.White.copy(0.8f), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (category.thumbRes != 0) {
            Image(painter = painterResource(id = category.thumbRes), contentDescription = category.title,
                modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        } else {
            Text(text = category.title.take(1), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
    }
}
