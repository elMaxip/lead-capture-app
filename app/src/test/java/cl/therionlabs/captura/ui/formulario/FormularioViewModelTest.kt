package cl.therionlabs.captura.ui.formulario

import cl.therionlabs.captura.data.local.AreaEntity
import cl.therionlabs.captura.data.local.CursoEntity
import cl.therionlabs.captura.data.local.ProspectoEntity
import cl.therionlabs.captura.data.network.ConnectivityObserver
import cl.therionlabs.captura.data.repository.AuthRepository
import cl.therionlabs.captura.data.repository.CatalogoRepository
import cl.therionlabs.captura.data.repository.ProspectoRepository
import cl.therionlabs.captura.data.sync.SyncScheduler
import cl.therionlabs.captura.domain.model.CanalContacto
import cl.therionlabs.captura.domain.model.EstadoSync
import cl.therionlabs.captura.domain.model.Modalidad
import cl.therionlabs.captura.domain.model.NivelEducativo
import cl.therionlabs.captura.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class FormularioViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val area1 = AreaEntity(1, "Salud")
    private val area2 = AreaEntity(2, "Tecnología")
    private val curso10 = CursoEntity(10, 1, "Enfermería")
    private val curso20 = CursoEntity(20, 2, "Programación")

    private val prospectoRepository = mockk<ProspectoRepository>()
    private val syncScheduler = mockk<SyncScheduler>()
    private val authRepository = mockk<AuthRepository>()
    private val catalogoRepository = mockk<CatalogoRepository>()
    private val connectivityObserver = mockk<ConnectivityObserver>()
    private val conectado = MutableStateFlow(true)
    private val pendientes = MutableStateFlow(0)

    @Before
    fun setUp() {
        every { connectivityObserver.conectado } returns conectado
        every { connectivityObserver.estaConectadoAhora() } answers { conectado.value }
        every { prospectoRepository.observarPendientes() } returns pendientes
        coEvery { prospectoRepository.guardar(any()) } just runs
        every { syncScheduler.programar() } just runs
        every { authRepository.cerrarSesion() } just runs
        every { catalogoRepository.observarAreas() } returns flowOf(listOf(area1, area2))
        every { catalogoRepository.observarCursos(1) } returns flowOf(listOf(curso10))
        every { catalogoRepository.observarCursos(2) } returns flowOf(listOf(curso20))
    }

    private fun crear() = FormularioViewModel(
        prospectoRepository, syncScheduler, authRepository, catalogoRepository, connectivityObserver,
    )

    private fun FormularioViewModel.completar() {
        onAction(FormularioAccion.OnNameChange("  Camila Rojas  "))
        onAction(FormularioAccion.OnEmailChange(" camila@example.com "))
        onAction(FormularioAccion.OnPhoneChange("1234 5678"))
        onAction(FormularioAccion.OnEducationChange(NivelEducativo.UNIVERSITARIA))
        onAction(FormularioAccion.OnAreaChange(area1))
        onAction(FormularioAccion.OnCourseChange(curso10))
        onAction(FormularioAccion.OnModeChange(Modalidad.PRESENCIAL))
        onAction(FormularioAccion.OnContactChange(CanalContacto.EMAIL))
        onAction(FormularioAccion.OnObservationsChange("  Interesada en becas  "))
    }

    @Test
    fun cargaLasAreasDelCatalogo() {
        val vm = crear()
        assertEquals(listOf(area1, area2), vm.uiState.value.areas)
        assertTrue(vm.uiState.value.cursos.isEmpty())
    }

    @Test
    fun seleccionarAreaCargaSusCursos() {
        val vm = crear()
        vm.onAction(FormularioAccion.OnAreaChange(area2))
        assertEquals(2, vm.uiState.value.areaId)
        assertEquals(listOf(curso20), vm.uiState.value.cursos)
    }

    @Test
    fun cambiarDeAreaLimpiaElCursoSeleccionado() {
        val vm = crear()
        vm.onAction(FormularioAccion.OnAreaChange(area1))
        vm.onAction(FormularioAccion.OnCourseChange(curso10))
        vm.onAction(FormularioAccion.OnAreaChange(area2))
        assertNull(vm.uiState.value.cursoId)
        assertEquals(listOf(curso20), vm.uiState.value.cursos)
    }

    @Test
    fun reseleccionarLaMismaAreaConservaElCurso() {
        val vm = crear()
        vm.onAction(FormularioAccion.OnAreaChange(area1))
        vm.onAction(FormularioAccion.OnCourseChange(curso10))
        vm.onAction(FormularioAccion.OnAreaChange(area1))
        assertEquals(10, vm.uiState.value.cursoId)
    }

    @Test
    fun telefonoSoloConservaOchoDigitos() {
        val vm = crear()
        vm.onAction(FormularioAccion.OnPhoneChange("+56 9 1234-56789"))
        assertEquals("56912345", vm.uiState.value.telefono)
    }

    @Test
    fun emailSeRecortaAlEditar() {
        val vm = crear()
        vm.onAction(FormularioAccion.OnEmailChange("  ana@example.com "))
        assertEquals("ana@example.com", vm.uiState.value.email)
    }

    @Test
    fun editarUnCampoLoMarcaComoTocado() {
        val vm = crear()
        vm.onAction(FormularioAccion.OnNameChange("A"))
        assertEquals(setOf(Campo.NOMBRE), vm.uiState.value.tocados)
    }

    @Test
    fun fieldTouchedMarcaElCampoUnaSolaVez() {
        val vm = crear()
        vm.onAction(FormularioAccion.FieldTouched(Campo.EMAIL))
        val antes = vm.uiState.value
        vm.onAction(FormularioAccion.FieldTouched(Campo.EMAIL))
        assertEquals(setOf(Campo.EMAIL), vm.uiState.value.tocados)
        assertTrue(antes === vm.uiState.value)
    }

    @Test
    fun guardarInvalidoMarcaTodoYEmitePrimerError() = runTest {
        val vm = crear()
        vm.onAction(FormularioAccion.OnNameChange("Camila Rojas"))
        vm.guardar()

        assertEquals(Campo.entries.toSet(), vm.uiState.value.tocados)
        assertEquals(FormularioEvento.ErrorValidacion(Campo.EMAIL), vm.eventosFlow.first())
        coVerify(exactly = 0) { prospectoRepository.guardar(any()) }
        verify(exactly = 0) { syncScheduler.programar() }
    }

    @Test
    fun guardarValidoPersisteProgramaSyncYReinicia() = runTest {
        val capturado = slot<ProspectoEntity>()
        coEvery { prospectoRepository.guardar(capture(capturado)) } just runs
        val vm = crear()
        vm.completar()

        val antes = System.currentTimeMillis()
        vm.guardar()

        assertEquals(FormularioEvento.Guardado(sinConexion = false), vm.eventosFlow.first())
        val p = capturado.captured
        assertEquals("Camila Rojas", p.nombre)
        assertEquals("camila@example.com", p.email)
        assertEquals("+56912345678", p.telefono)
        assertEquals(NivelEducativo.UNIVERSITARIA, p.nivelEducativo)
        assertEquals(10, p.cursoId)
        assertEquals(Modalidad.PRESENCIAL, p.modalidad)
        assertEquals(CanalContacto.EMAIL, p.canalContacto)
        assertEquals("Interesada en becas", p.observaciones)
        assertEquals(EstadoSync.PENDIENTE, p.estado)
        assertTrue(p.capturadoEn >= antes)
        assertTrue(p.id.isNotBlank())
        verify { syncScheduler.programar() }

        // El formulario queda limpio pero conserva el catálogo cargado.
        assertEquals(FormularioUiState(areas = listOf(area1, area2)), vm.uiState.value)
    }

    @Test
    fun observacionesVaciasSeGuardanComoNulas() = runTest {
        val capturado = slot<ProspectoEntity>()
        coEvery { prospectoRepository.guardar(capture(capturado)) } just runs
        val vm = crear()
        vm.completar()
        vm.onAction(FormularioAccion.OnObservationsChange("   "))
        vm.guardar()
        vm.eventosFlow.first()
        assertNull(capturado.captured.observaciones)
    }

    @Test
    fun guardarSinConexionLoInformaEnElEvento() = runTest {
        conectado.value = false
        val vm = crear()
        vm.completar()
        vm.guardar()
        assertEquals(FormularioEvento.Guardado(sinConexion = true), vm.eventosFlow.first())
    }

    @Test
    fun resumenCombinaPendientesYConectividad() = runTest {
        val vm = crear()
        backgroundScope.launch(mainRule.dispatcher) { vm.resumen.collect {} }

        pendientes.value = 3
        assertEquals(ResumenSync(pendientes = 3, sinConexion = false, cargando = false), vm.resumen.value)

        conectado.value = false
        assertEquals(ResumenSync(pendientes = 3, sinConexion = true, cargando = false), vm.resumen.value)
    }

    @Test
    fun cargarDatasetProgramaSyncSoloSiHayRegistros() = runTest {
        coEvery { prospectoRepository.cargarDatasetFicticio() } returns 5
        val vm = crear()
        vm.cargarDatasetFicticio()
        assertEquals(FormularioEvento.DatasetCargado(5), vm.eventosFlow.first())
        verify(exactly = 1) { syncScheduler.programar() }

        coEvery { prospectoRepository.cargarDatasetFicticio() } returns 0
        vm.cargarDatasetFicticio()
        assertEquals(FormularioEvento.DatasetCargado(0), vm.eventosFlow.first())
        verify(exactly = 1) { syncScheduler.programar() }
    }

    @Test
    fun cerrarSesionDelegaEnElRepositorio() {
        crear().cerrarSesion()
        verify { authRepository.cerrarSesion() }
    }
}
