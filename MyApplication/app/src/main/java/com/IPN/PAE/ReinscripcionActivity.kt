package com.IPN.PAE

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.IPN.PAE.api.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.IPN.PAE.ui.theme.MyApplicationTheme

class ReinscripcionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ReinscripcionScreen()
            }
        }
    }
}

@Composable
fun ReinscripcionScreen() {
    var estatus by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        estatus = withContext(Dispatchers.IO) {
            try { RetrofitClient.paeApi.yoSesion().body()?.datos?.estatus } catch (_: Exception) { null }
        }
        cargando = false
    }
    MainDrawerLayout(currentScreenTitle = "Reinscripción") { openDrawer ->
        Box(modifier = Modifier.fillMaxSize()) {
            FondoLavaBackground(modifier = Modifier.fillMaxSize())

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                TopHeader(title = "Reinscripción", onOpenDrawer = openDrawer)

                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0x33000000)),
                    border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Proceso de Reinscripción", style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(10.dp))
                        // Estatus real del alumno (GET /yo). Antes la pantalla mostraba datos inventados.
                        Text(
                            text = when {
                                cargando -> "Estatus: cargando…"
                                estatus.isNullOrBlank() -> "Estatus: no disponible"
                                else -> "Estatus: $estatus"
                            },
                            color = Color(0xFFFFB4A2),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "La reinscripción en línea todavía no está disponible en la app. Consulta tu cita y tu comprobante en el SAES o con Gestión Escolar.",
                            color = Color(0xFFE0E0E0),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}
