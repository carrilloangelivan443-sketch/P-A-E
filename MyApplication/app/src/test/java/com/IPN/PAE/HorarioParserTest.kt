package com.IPN.PAE

import com.IPN.PAE.data.BloqueHorario
import com.IPN.PAE.data.HorarioParser
import org.junit.Assert.assertEquals
import org.junit.Test

class HorarioParserTest {

    private fun b(dia: Int, ini: String?, fin: String?) = BloqueHorario(dia, ini?.let(::min), fin?.let(::min))
    private fun min(h: String) = h.split(":").let { it[0].toInt() * 60 + it[1].toInt() }

    @Test fun rangoDeDias() {
        assertEquals(
            (1..5).map { b(it, "07:00", "09:00") },
            HorarioParser.parse("Lunes a Viernes 07:00 - 09:00")
        )
    }

    @Test fun rangoAbreviadoConGuion() {
        assertEquals(
            (1..5).map { b(it, "13:00", "14:30") },
            HorarioParser.parse("Lun-Vie 13:00 a 14:30")
        )
    }

    @Test fun listaDeDiasConAcentos() {
        assertEquals(
            listOf(b(1, "07:00", "08:30"), b(3, "07:00", "08:30")),
            HorarioParser.parse("Lun, Mié 07:00-08:30")
        )
    }

    @Test fun horasDistintasPorDia() {
        assertEquals(
            listOf(b(1, "07:00", "08:30"), b(3, "10:00", "11:30")),
            HorarioParser.parse("Lunes 7:00-8:30, Miércoles 10:00-11:30")
        )
    }

    @Test fun horaAntesDeLosDias() {
        assertEquals(
            listOf(b(1, "07:00", "09:00"), b(4, "07:00", "09:00")),
            HorarioParser.parse("07:00 - 09:00 Lunes y Jueves")
        )
    }

    // Formato que arma el GROUP_CONCAT de horarios_5IV.sql / horarios_ficticios.sql
    @Test fun formatoDelServidor() {
        assertEquals(
            listOf(
                b(1, "16:00", "17:00"), b(2, "16:00", "17:00"), b(3, "07:00", "09:00"),
                b(5, "13:00", "15:00"), b(6, "09:00", "10:00")
            ),
            HorarioParser.parse("Lun 16-17, Mar 16-17, Mié 7-9, Vie 13-15, Sáb 9-10")
        )
    }

    @Test fun mismoDiaDosBloques() {
        assertEquals(
            listOf(b(1, "07:00", "09:00"), b(1, "13:00", "14:00")),
            HorarioParser.parse("Lun 7-9, Lun 13-14")
        )
    }

    @Test fun diasSinHora() {
        assertEquals(listOf(b(2, null, null)), HorarioParser.parse("Martes"))
    }

    @Test fun textoSinDias() {
        assertEquals(emptyList<BloqueHorario>(), HorarioParser.parse("Matutino"))
        assertEquals(emptyList<BloqueHorario>(), HorarioParser.parse("Sin horario registrado"))
        assertEquals(emptyList<BloqueHorario>(), HorarioParser.parse(null))
    }
}
