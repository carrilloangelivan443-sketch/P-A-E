package com.IPN.PAE.data

import java.text.Normalizer
import java.util.Locale

/**
 * Un bloque de clase en un día de la semana.
 * [dia]: 1 = lunes ... 7 = domingo. [inicio]/[fin]: minutos desde la medianoche, o null si el
 * texto del horario traía el día pero no la hora.
 */
data class BloqueHorario(val dia: Int, val inicio: Int?, val fin: Int?)

/**
 * Lee el texto libre del campo `horario` de un curso y lo convierte en bloques por día.
 *
 * Acepta formatos como:
 *  - "Lunes a Viernes 07:00 - 09:00"
 *  - "Lun, Mié 07:00-08:30"
 *  - "Lunes 7:00-8:30, Miércoles 10:00-11:30"
 *  - "Lun-Vie 13:00 a 14:30"
 *  - "07:00 - 09:00 Lunes y Jueves"
 *
 * Si no encuentra ningún día (por ejemplo "Matutino"), regresa una lista vacía.
 */
object HorarioParser {

    private val prefijosDia = listOf(
        1 to listOf("lunes", "lun", "lu"),
        2 to listOf("martes", "mar", "ma"),
        3 to listOf("miercoles", "mie", "mi", "mier"),
        4 to listOf("jueves", "jue", "ju"),
        5 to listOf("viernes", "vie", "vi"),
        6 to listOf("sabado", "sab", "sa"),
        7 to listOf("domingo", "dom", "do"),
    )

    private const val HORA = """(\d{1,2})(?:[:.](\d{2}))?\s*(?:hrs?|h)?"""
    private val token = Regex("""$HORA\s*(?:-|–|—|a|al)\s*$HORA|[a-z]+|[-–—]""")

    fun parse(horario: String?): List<BloqueHorario> {
        if (horario.isNullOrBlank()) return emptyList()
        val texto = Normalizer.normalize(horario, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)

        val bloques = mutableListOf<BloqueHorario>()
        val diasPendientes = mutableListOf<Int>()
        var ultimosDias: List<Int> = emptyList()
        var horaSinDias: Pair<Int, Int>? = null
        var hayRango = false   // vimos "lunes a" / "lun -" y esperamos el día final

        fun cerrar(inicio: Int?, fin: Int?) {
            diasPendientes.distinct().forEach { bloques += BloqueHorario(it, inicio, fin) }
            ultimosDias = diasPendientes.toList()
            diasPendientes.clear()
            hayRango = false
        }

        for (m in token.findAll(texto)) {
            val g = m.groupValues
            when {
                g[1].isNotEmpty() -> {
                    val inicio = minutos(g[1], g[2]) ?: continue
                    val fin = minutos(g[3], g[4]) ?: continue
                    when {
                        diasPendientes.isNotEmpty() -> cerrar(inicio, fin)
                        // "Lunes 7-9, 11-13": la segunda hora es del mismo día.
                        ultimosDias.isNotEmpty() ->
                            ultimosDias.forEach { bloques += BloqueHorario(it, inicio, fin) }
                        // La hora viene antes que los días.
                        else -> horaSinDias = inicio to fin
                    }
                    hayRango = false
                }
                else -> {
                    val palabra = m.value
                    val dia = diaDe(palabra)
                    when {
                        dia != null -> {
                            val anterior = diasPendientes.lastOrNull()
                            if (hayRango && anterior != null) {
                                var d: Int = anterior
                                while (d != dia) {
                                    d = d % 7 + 1
                                    diasPendientes += d
                                }
                            } else {
                                diasPendientes += dia
                            }
                            hayRango = false
                        }
                        palabra == "a" || palabra == "al" || palabra in listOf("-", "–", "—") ->
                            hayRango = diasPendientes.isNotEmpty()
                        else -> Unit // "y", "de", "hrs", etc.
                    }
                }
            }
        }

        if (diasPendientes.isNotEmpty()) {
            val h = horaSinDias
            cerrar(h?.first, h?.second)
        }
        return bloques.sortedWith(compareBy<BloqueHorario> { it.dia }.thenBy { it.inicio ?: Int.MAX_VALUE })
    }

    private fun diaDe(palabra: String): Int? =
        prefijosDia.firstOrNull { (_, nombres) -> palabra in nombres }?.first

    private fun minutos(h: String, m: String): Int? {
        val horas = h.toIntOrNull() ?: return null
        val mins = if (m.isEmpty()) 0 else m.toIntOrNull() ?: return null
        if (horas !in 0..23 || mins !in 0..59) return null
        return horas * 60 + mins
    }

    /** "07:00" a partir de minutos desde medianoche. */
    fun formato(minutos: Int): String = String.format(Locale.ROOT, "%02d:%02d", minutos / 60, minutos % 60)
}
