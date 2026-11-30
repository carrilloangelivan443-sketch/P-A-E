package com.IPN.PAE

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
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import com.IPN.PAE.ui.theme.MyApplicationTheme
import com.IPN.PAE.api.Anuncios
import com.IPN.PAE.api.Videollamadas
import com.IPN.PAE.api.horaCorta
import com.IPN.PAE.api.models.PaeSesionVideollamada
import kotlinx.coroutines.delay

class MateriaDetalleActivity : ComponentActivity() {
    companion object {
        /** Pestaña con la que abre la pantalla (0 Novedades, 1 Tareas, 2 En vivo). */
        const val EXTRA_PESTANA = "PESTANA"
        const val PESTANA_TAREAS = 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val nombreMateria = intent.getStringExtra("NOMBRE_MATERIA") ?: "Materia"
        val nombreProfesor = intent.getStringExtra("NOMBRE_PROFESOR") ?: "Profesor Asignado"
        // Los cursos se identifican por id_curso (no por el nombre de la materia).
        val idCurso = intent.getIntExtra("ID_CURSO", -1).takeIf { it > 0 }
            ?: intent.getStringExtra("ID_MATERIA")?.toIntOrNull()
        val pestanaInicial = intent.getIntExtra(EXTRA_PESTANA, 0).coerceIn(0, 2)

        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                MateriaDetalleScreen(
                    nombreMateria = nombreMateria,
                    nombreProfesor = nombreProfesor,
                    idCurso = idCurso,
                    pestanaInicial = pestanaInicial,
                ) { finish() }
            }
        }
    }
}

@Composable
fun MateriaDetalleScreen(
    nombreMateria: String,
    nombreProfesor: String,
    idCurso: Int?,
    pestanaInicial: Int = 0,
    onBack: () -> Unit
) {
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(pestanaInicial) }
    val tabs = listOf("Novedades", "Tareas", "En vivo")
    // La clase en vivo ocupa toda la pantalla; así cambiar de pestaña no saca al alumno de la llamada.
    var enClaseEnVivo by rememberSaveable { mutableStateOf(false) }

    if (enClaseEnVivo && idCurso != null) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF18191B)).systemBarsPadding()) {
            SalaClaseAlumno(
                idCurso = idCurso,
                channelName = nombreMateria,
                onLeave = { enClaseEnVivo = false }
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(DarkBg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            // --- HEADER DARK MINIMALISTA ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(DarkSurfaceAlt)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Regresar",
                        tint = TextWhite,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nombreMateria,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextWhite,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = nombreProfesor,
                        style = MaterialTheme.typography.bodySmall,
                        color = GuindaAccent
                    )
                }
            }

            // --- TAB ROW (Pestañas) ---
            TabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = DarkSurface,
                contentColor = TextWhite,
                indicator = { tabPositions ->
                    if (selectedTabIndex < tabPositions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                            color = GuindaAccent,
                            height = 3.dp
                        )
                    }
                }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        text = {
                            Text(
                                text = title,
                                fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Normal,
                                color = if (selectedTabIndex == index) TextWhite else TextMuted
                            )
                        }
                    )
                }
            }

            // --- CONTENIDO DE LAS PESTAÑAS (NOVEDADES, TAREAS, EN VIVO) ---
            Box(modifier = Modifier.weight(1f)) {
                when (selectedTabIndex) {
                    0 -> PestañaNovedades(idCurso)
                    1 -> PestañaTareas(idCurso)
                    2 -> PestañaVideollamada(idCurso) { enClaseEnVivo = true }
                }
            }
        }
    }
}

// ==========================================
// PESTAÑA 1: NOVEDADES / MURO DEL PROFESOR
// ==========================================
@Composable
fun PestañaNovedades(idCurso: Int?) {
    var listaAnuncios by remember { mutableStateOf<List<Anuncio>>(emptyList()) }
    var isLoading by remember { mutableStateOf(value = true) }
    var error by remember { mutableStateOf<String?>(null) }
    var recargar by remember { mutableIntStateOf(0) }

    LaunchedEffect(idCurso, recargar) {
        if (idCurso == null) {
            error = "No se pudo identificar la clase. Regresa e intenta de nuevo."
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        error = null
        Anuncios.listar(idCurso)
            .onSuccess { listaAnuncios = it }
            .onFailure { error = it.message }
        isLoading = false
    }

    Box(modifier = Modifier.fillMaxSize().background(DarkBg)) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = GuindaBright,
            )
        } else if (listaAnuncios.isEmpty() && error != null) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = error.orEmpty(), color = TextMuted, textAlign = TextAlign.Center)
                if (idCurso != null) {
                    TextButton(onClick = { recargar++ }) {
                        Text("Reintentar", color = GuindaAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else if (listaAnuncios.isEmpty()) {
            Text(
                text = "Aún no hay anuncios en esta clase.",
                color = TextMuted,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                listaAnuncios.forEach { anuncio ->
                    CardAnuncio(
                        autor = anuncio.autor,
                        fecha = anuncio.fecha,
                        mensaje = anuncio.mensaje,
                        idArchivo = anuncio.idArchivo,
                        nombreArchivo = anuncio.nombreArchivo,
                    )
                }
            }
        }
    }
}

@Composable
fun CardAnuncio(autor: String, fecha: String, mensaje: String, idArchivo: Int? = null, nombreArchivo: String? = null) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(GuindaBright),
                    contentAlignment = Alignment.Center
                ) {
                    Text(autor.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(text = autor, color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(text = fecha, color = TextMuted, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = mensaje,
                color = TextWhite.copy(alpha = 0.9f),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            if (idArchivo != null) {
                Spacer(modifier = Modifier.height(12.dp))
                ArchivoDeAnuncio(idArchivo = idArchivo, nombre = nombreArchivo, textColor = TextWhite)
            }
        }
    }
}

// PESTAÑA 2: TAREAS → ver TareasAlumno.kt (datos reales del servidor)

// ==========================================
// PESTAÑA 3: VIDEOLLAMADA Y CLASES EN LÍNEA (EN VIVO)
// ==========================================
@Composable
fun PestañaVideollamada(idCurso: Int?, onEntrar: () -> Unit) {
    var sesion by remember { mutableStateOf<PaeSesionVideollamada?>(null) }
    var cargando by remember { mutableStateOf(true) }

    // Estado real del servidor: se consulta al abrir la pestaña (y al volver de la llamada) y luego
    // cada SEGUNDOS_REVISION s. Si una consulta falla no se conserva el último estado: mostrar
    // "en vivo" con un dato viejo es justo lo que no debe pasar.
    LaunchedEffect(idCurso) {
        if (idCurso == null) { cargando = false; return@LaunchedEffect }
        while (true) {
            Videollamadas.consultar(idCurso)
                .onSuccess { sesion = it }
                .onFailure { sesion = null }
            cargando = false
            delay(Videollamadas.SEGUNDOS_REVISION * 1000)
        }
    }
    val enVivo = sesion?.enVivo == true

    Box(modifier = Modifier.fillMaxSize().background(DarkBg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.VideoCall,
                contentDescription = "Videollamada",
                tint = GuindaAccent,
                modifier = Modifier.size(80.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Aula Virtual (En Vivo)",
                style = MaterialTheme.typography.titleLarge,
                color = TextWhite,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (enVivo) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFE53935)))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = horaCorta(sesion?.inicio)?.let { "Clase en vivo desde las $it" } ?: "Clase en vivo",
                        color = TextWhite,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            Text(
                text = if (idCurso == null) "No se pudo identificar la clase. Regresa e intenta de nuevo."
                else "Tu asistencia se registra al entrar a la clase en vivo. Si el profesor aún no inicia, esperarás en la sala.",
                color = TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = onEntrar,
                enabled = idCurso != null && !cargando,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GuindaBright)
            ) {
                Text(
                    if (enVivo) "UNIRSE A LA CLASE EN VIVO" else "ENTRAR A LA SALA DE ESPERA",
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White
                )
            }
        }
    }
}
