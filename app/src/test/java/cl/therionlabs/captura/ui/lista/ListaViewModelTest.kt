package cl.therionlabs.captura.ui.lista

import cl.therionlabs.captura.R
import cl.therionlabs.captura.data.network.ConnectivityObserver
import cl.therionlabs.captura.data.remote.dto.ProspectoConsolidadoDto
import cl.therionlabs.captura.data.repository.AuthRepository
import cl.therionlabs.captura.data.repository.ProspectoRepository
import cl.therionlabs.captura.domain.model.Modalidad
import cl.therionlabs.captura.testutil.MainDispatcherRule
import cl.therionlabs.captura.testutil.httpException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.Instant

class ListaViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val prospectoRepository = mockk<ProspectoRepository>()
    private val authRepository = mockk<AuthRepository>()
    private val connectivityObserver = mockk<ConnectivityObserver>()
    private val conectado = MutableStateFlow(true)

    private val dto = ProspectoConsolidadoDto(
        id = "1",
        nombre = "Camila Rojas",
        email = "camila@example.com",
        telefono = "+56912345678",
        nivelEducativo = "TECNICO_PROFESIONAL",
        cursoNombre = "Enfermería",
        areaNombre = "Salud",
        modalidad = "ONLINE",
        canalContacto = "WHATSAPP",
        observaciones = null,
        capturadoEn = "2026-11-01T12:30:00Z",
    )

    @Before
    fun setUp() {
        every { connectivityObserver.conectado } returns conectado
        every { connectivityObserver.estaConectadoAhora() } answers { conectado.value }
        every { authRepository.cerrarSesion() } just runs
    }

    private fun crear() = ListaViewModel(prospectoRepository, authRepository, connectivityObserver)

    @Test
    fun cargaYMapeaLosProspectos() = runTest {
        coEvery { prospectoRepository.listarConsolidados() } returns listOf(dto)
        val vm = crear()
        backgroundScope.launch(mainRule.dispatcher) { vm.uiState.collect {} }

        val estado = vm.uiState.value
        assertFalse(estado.cargando)
        assertFalse(estado.actualizando)
        assertNull(estado.error)
        assertEquals(
            listOf(
                ProspectoItem(
                    id = "1",
                    nombre = "Camila Rojas",
                    email = "camila@example.com",
                    telefono = "+56912345678",
                    nivelEducativo = "Técnico profesional",
                    curso = "Enfermería",
                    area = "Salud",
                    modalidad = Modalidad.ONLINE,
                    canalContacto = "WhatsApp",
                    observaciones = null,
                    capturadoEn = Instant.parse("2026-11-01T12:30:00Z").toEpochMilli(),
                ),
            ),
            estado.prospectos,
        )
    }

    @Test
    fun valoresDesconocidosSeMuestranTalCual() = runTest {
        coEvery { prospectoRepository.listarConsolidados() } returns
            listOf(dto.copy(nivelEducativo = "DOCTORADO", modalidad = "HIBRIDA", canalContacto = "SMS"))
        val vm = crear()
        backgroundScope.launch(mainRule.dispatcher) { vm.uiState.collect {} }

        val item = vm.uiState.value.prospectos.single()
        assertEquals("DOCTORADO", item.nivelEducativo)
        assertEquals(Modalidad.PRESENCIAL, item.modalidad)
        assertEquals("SMS", item.canalContacto)
    }

    @Test
    fun errorDeConexion() = verificarError(IOException(), R.string.lista_error_conexion)

    @Test
    fun errorDeServidor() = verificarError(httpException(500), R.string.lista_error_servidor)

    private fun verificarError(error: Throwable, esperado: Int) = runTest {
        coEvery { prospectoRepository.listarConsolidados() } throws error
        val vm = crear()
        backgroundScope.launch(mainRule.dispatcher) { vm.uiState.collect {} }

        val estado = vm.uiState.value
        assertEquals(esperado, estado.error)
        assertFalse(estado.cargando)
        assertTrue(estado.prospectos.isEmpty())
    }

    @Test
    fun actualizarConservaDatosPreviosSiFalla() = runTest {
        coEvery { prospectoRepository.listarConsolidados() } returns listOf(dto)
        val vm = crear()
        backgroundScope.launch(mainRule.dispatcher) { vm.uiState.collect {} }

        coEvery { prospectoRepository.listarConsolidados() } throws IOException()
        vm.actualizar()

        val estado = vm.uiState.value
        assertEquals(1, estado.prospectos.size)
        assertEquals(R.string.lista_error_conexion, estado.error)
        coVerify(exactly = 2) { prospectoRepository.listarConsolidados() }
    }

    @Test
    fun reflejaElEstadoDeConectividad() = runTest {
        coEvery { prospectoRepository.listarConsolidados() } returns emptyList()
        val vm = crear()
        backgroundScope.launch(mainRule.dispatcher) { vm.uiState.collect {} }

        assertFalse(vm.uiState.value.sinConexion)
        conectado.value = false
        assertTrue(vm.uiState.value.sinConexion)
    }

    @Test
    fun cerrarSesionDelegaEnElRepositorio() {
        coEvery { prospectoRepository.listarConsolidados() } returns emptyList()
        crear().cerrarSesion()
        verify { authRepository.cerrarSesion() }
    }
}
