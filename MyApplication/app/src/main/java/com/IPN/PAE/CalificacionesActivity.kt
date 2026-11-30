package com.IPN.PAE

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.IPN.PAE.api.RetrofitClient
import com.IPN.PAE.data.SessionManager
import com.IPN.PAE.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.round

data class CalificacionMateria(
    val nombre: String,
    val u1: String,
    val u2: String,
    val u3: String,
    val final: String,
)

class CalificacionesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                CalificacionesScreen { finish() }
            }
        }
    }
}

@Composable
fun CalificacionesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // La sesión se guarda en SessionManager (cifrado); antes se leía "SesionIPN", la boleta
    // salía vacía y nunca se pedían las calificaciones.
    val sessionManager = remember { SessionManager(context) }
    val boleta = remember { sessionManager.getBoleta().orEmpty() }

    var listaCalificaciones by remember { mutableStateOf<List<CalificacionMateria>>(emptyList()) }
    var isLoading by remember { mutableStateOf(value = true) }
    var hayError by remember { mutableStateOf(false) }
    var recargar by remember { mutableIntStateOf(0) }

    LaunchedEffect(boleta, recargar) {
        isLoading = true
        hayError = false
        if (boleta.isNotBlank()) {
            withContext(Dispatchers.IO) {
                try {
                    val response = RetrofitClient.authApi.getCalificaciones(boleta)
                    if (response.isSuccessful && response.body()?.success == true) {
                        val dtos = response.body()?.data ?: emptyList()
                        val materiasTemp = dtos.map { dto ->
                            var promedioFinal = dto.final
                            if (promedioFinal == "-" || promedioFinal.isBlank()) {
                                val validas = listOfNotNull(dto.u1.toFloatOrNull(), dto.u2.toFloatOrNull(), dto.u3.toFloatOrNull())
                                if (validas.isNotEmpty()) {
                                    val promedio = validas.sum() / validas.size
                                    promedioFinal = (round(promedio * 10.0) / 10.0).toString()
                                }
                            }
                            CalificacionMateria(
                                nombre = dto.materia,
                                u1 = dto.u1,
                                u2 = dto.u2,
                                u3 = dto.u3,
                                final = promedioFinal
                            )
                        }
                        withContext(Dispatchers.Main) {
                            listaCalificaciones = materiasTemp.sortedBy { it.nombre }
                            isLoading = false
                        }
                    } else {
                        withContext(Dispatchers.Main) { isLoading = false; hayError = true }
                    }
                } catch (_: Exception) {
                    withContext(Dispatchers.Main) { isLoading = false; hayError = true }
                }
            }
        } else {
            isLoading = false
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(DarkBg)) {
        Column(
            modifier = Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(DarkSurface)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Regresar", tint = TextWhite, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text("Calificaciones", style = MaterialTheme.typography.titleLarge, color = TextWhite, fontWeight = FontWeight.Bold)
            }

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = GuindaBright)
                    }
                } else if (listaCalificaciones.isEmpty() && hayError) {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "No se pudieron cargar tus calificaciones.", color = TextMuted, textAlign = TextAlign.Center)
                        TextButton(onClick = { recargar++ }) {
                            Text("Reintentar", color = GuindaAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (listaCalificaciones.isEmpty()) {
                    Text(text = "No hay calificaciones registradas.", color = TextMuted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                } else {
                    TarjetaPromedioGeneral(listaCalificaciones)
                    for (materia in listaCalificaciones) {
                        TarjetaMateria(materia)
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** Promedio de las calificaciones finales numéricas (las materias sin calificación no cuentan). */
@Composable
fun TarjetaPromedioGeneral(lista: List<CalificacionMateria>) {
    val finales = lista.mapNotNull { it.final.replace(',', '.').toDoubleOrNull() }
    if (finales.isEmpty()) return
    val promedio = round(finales.average() * 100.0) / 100.0
    val reprobadas = finales.count { it < 6.0 }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        shape = RoundedCornerShape(22.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Promedio general", color = TextWhite, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${finales.size} de ${lista.size} materias con calificación" +
                        if (reprobadas > 0) " • $reprobadas por debajo de 6" else "",
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }
            Text(
                text = promedio.toString(),
                color = GuindaAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp
            )
        }
    }
}

@Composable
fun TarjetaMateria(calificacion: CalificacionMateria) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        shape = RoundedCornerShape(22.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = calificacion.nombre,
                style = MaterialTheme.typography.titleMedium,
                color = TextWhite,
                fontWeight = FontWeight.Bold,
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = DarkBorder,
                thickness = 1.dp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ElementoCalificacion(titulo = "Unidad 1", valor = calificacion.u1)
                ElementoCalificacion(titulo = "Unidad 2", valor = calificacion.u2)
                ElementoCalificacion(titulo = "Unidad 3", valor = calificacion.u3)
                ElementoCalificacion(titulo = "Final", valor = calificacion.final, esFinal = true)
            }
        }
    }
}

@Composable
fun ElementoCalificacion(titulo: String, valor: String, esFinal: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = titulo,
            color = if (esFinal) GuindaAccent else TextMuted,
            fontSize = 12.sp,
            fontWeight = if (esFinal) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = valor,
            color = if (esFinal) Color.White else TextWhite,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
        )
    }
}
