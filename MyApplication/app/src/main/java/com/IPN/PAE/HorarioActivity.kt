package com.IPN.PAE

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.IPN.PAE.api.RetrofitClient
import com.IPN.PAE.api.models.MateriaDto
import com.IPN.PAE.data.BloqueHorario
import com.IPN.PAE.data.HorarioParser
import com.IPN.PAE.data.SessionManager
import com.IPN.PAE.ui.theme.MyApplicationTheme
import java.util.Calendar

class HorarioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                HorarioScreen()
            }
        }
    }
}

/** Una clase en un día concreto. */
private data class ClaseDelDia(val materia: MateriaDto, val bloque: BloqueHorario)

private val nombresDia = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")
private val nombresDiaLargo = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

/** Día de hoy como 1 = lunes ... 7 = domingo. */
private fun diaDeHoy(): Int = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1

private fun minutoActual(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

@Composable
fun HorarioScreen() {
    val context = LocalContext.current
    val sessionManager = remember { SessionManager(context) }
    val grupo = remember { sessionManager.getGrupo().orEmpty() }
    val horarioUrl = remember { sessionManager.getHorarioUrl().orEmpty() }

    // Imagen del horario del grupo (respaldo): URL de la sesión o imagen incluida en la app.
    val imagenGrupo = remember(grupo) {
        when (grupo.trim().uppercase()) {
            "5IV11" -> R.drawable.horario_5iv11
            "5IV12" -> R.drawable.horario_5iv12
            "6IV11" -> R.drawable.horario_6iv11
            else -> null
        }
    }
    val hayImagen = horarioUrl.isNotBlank() || imagenGrupo != null

    var materias by remember { mutableStateOf<List<MateriaDto>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var recargar by remember { mutableIntStateOf(0) }

    LaunchedEffect(recargar) {
        cargando = true
        error = false
        val lista = try {
            RetrofitClient.authApi.getMaterias(grupo).body()?.data
        } catch (_: Exception) {
            null
        }
        if (lista == null) error = true else materias = lista
        cargando = false
    }

    val clases = remember(materias) {
        materias.flatMap { m -> HorarioParser.parse(m.horario).map { ClaseDelDia(m, it) } }
    }
    val sinHorario = remember(materias, clases) {
        val conHorario = clases.map { it.materia }.toSet()
        materias.filter { it !in conHorario }
    }
    // Domingo solo aparece si alguna clase cae en domingo.
    val diasVisibles = remember(clases) { if (clases.any { it.bloque.dia == 7 }) (1..7).toList() else (1..6).toList() }
    val hoy = remember { diaDeHoy() }
    var diaSeleccionado by rememberSaveable { mutableIntStateOf(if (hoy in 1..6) hoy else 1) }
    var verImagen by rememberSaveable { mutableStateOf(false) }

    MainDrawerLayout(currentScreenTitle = "Horario de Clases") { openDrawer ->
        Box(modifier = Modifier.fillMaxSize().background(DarkBg)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                TopHeader(title = "Horario de Clases", onOpenDrawer = openDrawer)

                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (grupo.isNotBlank()) {
                        Text("Grupo $grupo", color = TextMuted, fontSize = 13.sp)
                    }

                    when {
                        cargando -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = GuindaBright)
                        }

                        error -> TarjetaMensaje(
                            texto = "No se pudo cargar tu horario.",
                            accion = "Reintentar",
                            onAccion = { recargar++ }
                        )

                        materias.isEmpty() -> TarjetaMensaje(texto = "No tienes materias inscritas.")

                        else -> {
                            // Selector de día
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                diasVisibles.forEach { dia ->
                                    val seleccionado = dia == diaSeleccionado
                                    val cuantas = clases.count { it.bloque.dia == dia }
                                    FilterChip(
                                        selected = seleccionado,
                                        onClick = { diaSeleccionado = dia },
                                        label = {
                                            Text(
                                                nombresDia[dia - 1] + if (cuantas > 0) " · $cuantas" else "",
                                                fontWeight = if (seleccionado || dia == hoy) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        shape = CircleShape,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = DarkSurface,
                                            labelColor = if (dia == hoy) TextWhite else TextMuted,
                                            selectedContainerColor = GuindaBright,
                                            selectedLabelColor = Color.White
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = seleccionado,
                                            borderColor = if (dia == hoy) GuindaAccent else DarkBorder,
                                            selectedBorderColor = GuindaBright
                                        )
                                    )
                                }
                            }

                            Text(
                                nombresDiaLargo[diaSeleccionado - 1] + if (diaSeleccionado == hoy) " (hoy)" else "",
                                color = TextWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )

                            val delDia = clases.filter { it.bloque.dia == diaSeleccionado }
                                .sortedBy { it.bloque.inicio ?: Int.MAX_VALUE }
                            if (delDia.isEmpty()) {
                                TarjetaMensaje(texto = "No tienes clases este día.")
                            } else {
                                val ahora = minutoActual()
                                delDia.forEach { c ->
                                    val b = c.bloque
                                    val enCurso = diaSeleccionado == hoy && b.inicio != null && b.fin != null &&
                                        ahora in b.inicio until b.fin
                                    TarjetaClase(c, enCurso)
                                }
                            }

                            if (sinHorario.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Sin horario definido", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    "El servidor no tiene días y horas para estas materias.",
                                    color = TextMuted,
                                    fontSize = 12.sp
                                )
                                sinHorario.forEach { m -> TarjetaSinHorario(m) }
                            }
                        }
                    }

                    // Respaldo: imagen oficial del horario del grupo
                    if (hayImagen) {
                        Spacer(Modifier.height(4.dp))
                        // Si no se pudo armar el horario, la imagen se muestra abierta.
                        val abierta = verImagen || (!cargando && clases.isEmpty())
                        TextButton(onClick = { verImagen = !abierta }) {
                            Text(
                                if (abierta) "Ocultar imagen del horario del grupo" else "Ver imagen del horario del grupo",
                                color = GuindaAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (abierta) {
                            if (horarioUrl.isNotBlank()) {
                                AsyncImage(
                                    model = horarioUrl,
                                    contentDescription = "Horario del grupo $grupo",
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.FillWidth
                                )
                            } else if (imagenGrupo != null) {
                                Image(
                                    painter = painterResource(id = imagenGrupo),
                                    contentDescription = "Horario del grupo $grupo",
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.FillWidth
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun TarjetaClase(c: ClaseDelDia, enCurso: Boolean) {
    val b = c.bloque
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = DarkSurface,
        border = BorderStroke(if (enCurso) 2.dp else 1.dp, if (enCurso) GuindaAccent else DarkBorder)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.width(64.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (b.inicio != null) {
                    Text(HorarioParser.formato(b.inicio), color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (b.fin != null) {
                        Text(HorarioParser.formato(b.fin), color = TextMuted, fontSize = 13.sp)
                    }
                } else {
                    Text("—", color = TextMuted, fontSize = 15.sp)
                }
            }
            Box(
                Modifier
                    .padding(horizontal = 12.dp)
                    .width(3.dp)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(if (enCurso) GuindaAccent else GuindaBright)
            )
            Column(modifier = Modifier.weight(1f)) {
                if (enCurso) {
                    Text("AHORA", color = GuindaAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Text(
                    c.materia.nombre,
                    color = TextWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val detalle = listOf(
                    // El servidor a veces ya manda "Aula 101"; solo se antepone si falta.
                    c.materia.aula.trim().takeIf { it.isNotBlank() }
                        ?.let { if (it.startsWith("aula", ignoreCase = true)) it else "Aula $it" },
                    c.materia.profesor.takeIf { it.isNotBlank() }
                ).filterNotNull().joinToString(" · ")
                if (detalle.isNotEmpty()) {
                    Text(detalle, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TarjetaSinHorario(m: MateriaDto) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(m.nombre, color = TextWhite, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (m.horario.isNotBlank()) {
                Text(m.horario, color = TextMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TarjetaMensaje(texto: String, accion: String? = null, onAccion: () -> Unit = {}) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(texto, color = TextMuted, textAlign = TextAlign.Center)
            if (accion != null) {
                TextButton(onClick = onAccion) {
                    Text(accion, color = GuindaAccent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
