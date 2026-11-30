package cl.therionlabs.captura.ui.formulario

import cl.therionlabs.captura.data.local.AreaEntity
import cl.therionlabs.captura.data.local.CursoEntity
import cl.therionlabs.captura.domain.model.CanalContacto
import cl.therionlabs.captura.domain.model.Modalidad
import cl.therionlabs.captura.domain.model.NivelEducativo
import cl.therionlabs.captura.domain.validation.ProspectoValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormularioUiStateTest {

    private val valido = FormularioUiState(
        nombre = "Camila Rojas",
        email = "camila@example.com",
        telefono = "12345678",
        nivelEducativo = NivelEducativo.MEDIA,
        areaId = 1,
        cursoId = 10,
        modalidad = Modalidad.ONLINE,
        canalContacto = CanalContacto.WHATSAPP,
    )

    @Test
    fun estadoInicialTieneErroresEnTodosLosCamposObligatorios() {
        val estado = FormularioUiState()
        assertFalse(estado.esValido)
        assertEquals(Campo.entries.toSet() - Campo.OBSERVACIONES, estado.errores.keys)
        assertEquals(ProspectoValidator.MSG_NOMBRE_VACIO, estado.errores[Campo.NOMBRE])
        assertEquals(ProspectoValidator.MSG_SELECCION, estado.errores[Campo.AREA])
    }

    @Test
    fun estadoCompletoEsValido() {
        assertTrue(valido.esValido)
        assertTrue(valido.errores.isEmpty())
    }

    @Test
    fun observacionesDemasiadoLargasInvalidanElFormulario() {
        val estado = valido.copy(observaciones = "a".repeat(501))
        assertFalse(estado.esValido)
        assertEquals(setOf(Campo.OBSERVACIONES), estado.errores.keys)
    }

    @Test
    fun errorVisibleSoloParaCamposTocados() {
        val estado = FormularioUiState(tocados = setOf(Campo.EMAIL))
        assertEquals(ProspectoValidator.MSG_EMAIL, estado.errorVisible(Campo.EMAIL))
        assertNull(estado.errorVisible(Campo.NOMBRE))
    }

    @Test
    fun errorVisibleEsNuloSiElCampoTocadoEsValido() {
        val estado = valido.copy(tocados = Campo.entries.toSet())
        Campo.entries.forEach { assertNull(it.name, estado.errorVisible(it)) }
    }

    @Test
    fun seleccionesResuelvenEntidades() {
        val area = AreaEntity(1, "Salud")
        val curso = CursoEntity(10, 1, "Enfermería")
        val estado = valido.copy(areas = listOf(AreaEntity(2, "Otra"), area), cursos = listOf(curso))
        assertEquals(area, estado.areaSeleccionada)
        assertEquals(curso, estado.cursoSeleccionado)
        assertNull(estado.copy(areaId = 99).areaSeleccionada)
        assertNull(estado.copy(cursoId = null).cursoSeleccionado)
    }
}
