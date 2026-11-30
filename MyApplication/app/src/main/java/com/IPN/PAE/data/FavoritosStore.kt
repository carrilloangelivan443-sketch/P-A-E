package com.IPN.PAE.data

import android.content.Context
import androidx.core.content.edit
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

/**
 * Materias marcadas como favoritas. Se guardan por usuario (boleta) para que
 * sigan ahí aunque se cierre la sesión.
 */
class FavoritosStore(context: Context, usuario: String) {
    private val prefs = context.applicationContext.getSharedPreferences("AppConfig", Context.MODE_PRIVATE)
    private val key = "materias_favoritas_" + usuario.filter { it.isLetterOrDigit() }.ifBlank { "local" }

    fun obtener(): Set<String> = prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    fun alternar(idMateria: String): Set<String> {
        val actual = obtener().toMutableSet()
        if (!actual.add(idMateria)) actual.remove(idMateria)
        prefs.edit { putStringSet(key, actual) }
        return actual
    }
}

/**
 * Indica si el texto de horario de una materia menciona el día de hoy
 * (acepta "Lunes", "LUN", "Lu", "Miércoles", "Mie", etc.).
 */
fun horarioIncluyeHoy(horario: String, calendar: Calendar = Calendar.getInstance()): Boolean {
    val dias = mapOf(
        Calendar.MONDAY to listOf("lunes", "lun", "lu"),
        Calendar.TUESDAY to listOf("martes", "mar", "ma"),
        Calendar.WEDNESDAY to listOf("miercoles", "mie", "mi"),
        Calendar.THURSDAY to listOf("jueves", "jue", "ju"),
        Calendar.FRIDAY to listOf("viernes", "vie", "vi"),
        Calendar.SATURDAY to listOf("sabado", "sab", "sa"),
        Calendar.SUNDAY to listOf("domingo", "dom", "do")
    )
    val hoy = dias[calendar.get(Calendar.DAY_OF_WEEK)] ?: return false
    val palabras = Normalizer.normalize(horario, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .split(Regex("[^a-z]+"))
        .filter { it.isNotBlank() }
    return palabras.any { it in hoy }
}
