package cl.therionlabs.captura.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import cl.therionlabs.captura.data.local.ProspectoEntity
import cl.therionlabs.captura.data.remote.dto.RechazadoDto
import cl.therionlabs.captura.data.remote.dto.SyncResponseDto
import cl.therionlabs.captura.data.repository.CatalogoRepository
import cl.therionlabs.captura.data.repository.ProspectoRepository
import cl.therionlabs.captura.data.session.Sesion
import cl.therionlabs.captura.data.session.SessionManager
import cl.therionlabs.captura.domain.model.CanalContacto
import cl.therionlabs.captura.domain.model.EstadoSync
import cl.therionlabs.captura.domain.model.Modalidad
import cl.therionlabs.captura.domain.model.NivelEducativo
import cl.therionlabs.captura.domain.model.Rol
import cl.therionlabs.captura.testutil.httpException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class SyncWorkerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prospectoRepository = mockk<ProspectoRepository>()
    private val catalogoRepository = mockk<CatalogoRepository>()
    private val sessionManager = mockk<SessionManager>()
    private val sesion = MutableStateFlow<Sesion?>(Sesion("tok", "ana", "Ana", Rol.CAPTADOR))

    @Before
    fun setUp() {
        every { sessionManager.sesion } returns sesion
        coEvery { catalogoRepository.refrescar() } just runs
        coEvery { prospectoRepository.pendientes() } returns emptyList()
        coEvery { prospectoRepository.marcarSincronizados(any()) } just runs
    }

    private fun crearWorker(): SyncWorker =
        TestListenableWorkerBuilder<SyncWorker>(context)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker = SyncWorker(
                    appContext, workerParameters, prospectoRepository, catalogoRepository, sessionManager,
                )
            })
            .build()

    private fun prospectos(n: Int) = (1..n).map { i ->
        ProspectoEntity(
            id = "p$i",
            nombre = "Prospecto $i",
            email = "p$i@example.com",
            telefono = "+56912345678",
            nivelEducativo = NivelEducativo.MEDIA,
            cursoId = 1,
            modalidad = Modalidad.ONLINE,
            canalContacto = CanalContacto.EMAIL,
            observaciones = null,
            capturadoEn = i.toLong(),
            estado = EstadoSync.PENDIENTE,
        )
    }

    private fun aceptarTodo() {
        coEvery { prospectoRepository.enviar(any()) } answers {
            SyncResponseDto(firstArg<List<ProspectoEntity>>().map { it.id }, emptyList())
        }
    }

    @Test
    fun sinSesionNoHaceNada() = runTest {
        sesion.value = null
        assertEquals(ListenableWorker.Result.success(), crearWorker().doWork())
        coVerify(exactly = 0) { catalogoRepository.refrescar() }
        coVerify(exactly = 0) { prospectoRepository.pendientes() }
    }

    @Test
    fun administrativoNoSincroniza() = runTest {
        sesion.value = Sesion("tok", "admin", "Admin", Rol.ADMINISTRATIVO)
        assertEquals(ListenableWorker.Result.success(), crearWorker().doWork())
        coVerify(exactly = 0) { prospectoRepository.pendientes() }
    }

    @Test
    fun sinPendientesSoloRefrescaElCatalogo() = runTest {
        assertEquals(ListenableWorker.Result.success(), crearWorker().doWork())
        coVerify { catalogoRepository.refrescar() }
        coVerify(exactly = 0) { prospectoRepository.enviar(any()) }
    }

    @Test
    fun enviaEnLotesDe50YMarcaLosSincronizados() = runTest {
        val todos = prospectos(120)
        coEvery { prospectoRepository.pendientes() } returns todos
        aceptarTodo()

        assertEquals(ListenableWorker.Result.success(), crearWorker().doWork())

        coVerifyOrder {
            prospectoRepository.enviar(todos.subList(0, 50))
            prospectoRepository.marcarSincronizados(todos.subList(0, 50).map { it.id })
            prospectoRepository.enviar(todos.subList(50, 100))
            prospectoRepository.marcarSincronizados(todos.subList(50, 100).map { it.id })
            prospectoRepository.enviar(todos.subList(100, 120))
            prospectoRepository.marcarSincronizados(todos.subList(100, 120).map { it.id })
        }
    }

    @Test
    fun losRechazadosNoSeMarcanYElTrabajoTermina() = runTest {
        coEvery { prospectoRepository.pendientes() } returns prospectos(3)
        coEvery { prospectoRepository.enviar(any()) } returns SyncResponseDto(
            sincronizados = listOf("p1", "p3"),
            rechazados = listOf(RechazadoDto("p2", mapOf("email" to "Correo inválido"))),
        )

        assertEquals(ListenableWorker.Result.success(), crearWorker().doWork())
        coVerify { prospectoRepository.marcarSincronizados(listOf("p1", "p3")) }
    }

    @Test
    fun unFalloDelCatalogoNoImpideSincronizar() = runTest {
        coEvery { catalogoRepository.refrescar() } throws IOException()
        coEvery { prospectoRepository.pendientes() } returns prospectos(2)
        aceptarTodo()

        assertEquals(ListenableWorker.Result.success(), crearWorker().doWork())
        coVerify { prospectoRepository.marcarSincronizados(listOf("p1", "p2")) }
    }

    @Test
    fun sinRedReintenta() = verificarResultado(IOException(), ListenableWorker.Result.retry())

    @Test
    fun error5xxReintenta() = verificarResultado(httpException(503), ListenableWorker.Result.retry())

    @Test
    fun error4xxFalla() = verificarResultado(httpException(400), ListenableWorker.Result.failure())

    @Test
    fun unLoteFallidoConservaLosLotesAnteriores() = runTest {
        val todos = prospectos(60)
        coEvery { prospectoRepository.pendientes() } returns todos
        coEvery { prospectoRepository.enviar(todos.subList(0, 50)) } returns
            SyncResponseDto(todos.subList(0, 50).map { it.id }, emptyList())
        coEvery { prospectoRepository.enviar(todos.subList(50, 60)) } throws IOException()

        assertEquals(ListenableWorker.Result.retry(), crearWorker().doWork())
        coVerify(exactly = 1) { prospectoRepository.marcarSincronizados(any()) }
    }

    private fun verificarResultado(error: Throwable, esperado: ListenableWorker.Result) = runTest {
        coEvery { prospectoRepository.pendientes() } returns prospectos(1)
        coEvery { prospectoRepository.enviar(any()) } throws error

        assertEquals(esperado, crearWorker().doWork())
        coVerify(exactly = 0) { prospectoRepository.marcarSincronizados(any()) }
    }
}
