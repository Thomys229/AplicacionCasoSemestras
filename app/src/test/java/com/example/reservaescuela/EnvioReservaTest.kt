package com.example.reservaescuela

import android.app.Application
import com.example.reservaescuela.data.*
import com.example.reservaescuela.ui.components.diaDisponible
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnvioReservaTest {
    @Test fun conservaSolicitudConElMismoIdAlReabrir() {
        val app: Application = RuntimeEnvironment.getApplication()
        val s = SolicitudNube(UUID.randomUUID().toString(), 1, "2027-01-04", "09:00", "10:00", 3, "Ensayo")
        val cola = ColaReservas(app)
        assertTrue(cola.guardar("docente", EnCola(s)))
        assertTrue(cola.guardar("docente", EnCola(s)))
        assertEquals(listOf(EnCola(s)), ColaReservas(app).listar("docente"))
        assertTrue(cola.listar("inspectoria").isEmpty())
    }

    @Test fun reenviaTrasPerderLaRespuestaYRetiraSoloAlConfirmar() = kotlinx.coroutines.test.runTest {
        val cola = ColaReservas(RuntimeEnvironment.getApplication())
        val s = SolicitudNube(UUID.randomUUID().toString(), 1, "2027-01-04", "09:00", "10:00", 3, "Club")
        val recibidos = mutableSetOf<String>()
        cola.guardar("docente", EnCola(s))
        assertFalse(sincronizar(cola, "docente", s.id) {
            recibidos.add(it.id)
            throw java.io.IOException("Respuesta interrumpida")
        })
        assertEquals(s, cola.listar("docente").single().solicitud)
        assertTrue(sincronizar(cola, "docente", s.id) { recibidos.add(it.id) })
        assertEquals(setOf(s.id), recibidos)
        assertTrue(cola.listar("docente").isEmpty())
    }

    @Test fun calendarioExcluyeEventosFinesDeSemanaYFechasAnteriores() {
        val lunes = LocalDate.parse("2026-12-07")
        val cierres = setOf("2026-12-08")
        assertTrue(diaDisponible(lunes, lunes, cierres))
        for (fecha in listOf("2026-12-04","2026-12-08","2026-12-12","2026-12-13"))
            assertFalse(diaDisponible(LocalDate.parse(fecha), lunes, cierres))
    }

    @Test fun reintentaSoloErroresTransitorios() {
        listOf(408,429,500,503).forEach { assertTrue(reintentable(it)) }
        listOf(400,401,403,409).forEach { assertFalse(reintentable(it)) }
    }
}
