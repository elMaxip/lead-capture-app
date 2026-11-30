package cl.therionlabs.captura.data.repository

import android.content.Context
import cl.therionlabs.captura.data.local.ProspectoDao
import cl.therionlabs.captura.data.local.ProspectoEntity
import cl.therionlabs.captura.data.remote.ApiService
import cl.therionlabs.captura.data.remote.dto.SyncRequestDto
import cl.therionlabs.captura.data.remote.dto.SyncResponseDto
import cl.therionlabs.captura.data.remote.dto.toDto
import cl.therionlabs.captura.domain.model.CanalContacto
import cl.therionlabs.captura.domain.model.EstadoSync
import cl.therionlabs.captura.domain.model.Modalidad
import cl.therionlabs.captura.domain.model.NivelEducativo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit

class ProspectoRepositoryTest {

    private val dao = mockk<ProspectoDao>()
    private val api = mockk<ApiService>()
    private val context = mockk<Context>()
    private val repo = ProspectoRepository(dao, api, Json { ignoreUnknownKeys = true }, context)

    private val prospecto = ProspectoEntity(
        id = "abc",
        nombre = "Camila",
        email = "c@example.com",
        telefono = "+56912345678",
        nivelEducativo = NivelEducativo.MEDIA,
        cursoId = 1,
        modalidad = Modalidad.ONLINE,
        canalContacto = CanalContacto.EMAIL,
        observaciones = null,
        capturadoEn = 0L,
        estado = EstadoSync.PENDIENTE,
    )

    @Test
    fun marcarSincronizadosIgnoraListasVacias() = runTest {
        repo.marcarSincronizados(emptyList())
        coVerify(exactly = 0) { dao.marcarSincronizados(any()) }
    }

    @Test
    fun marcarSincronizadosDelegaEnElDao() = runTest {
        coEvery { dao.marcarSincronizados(any()) } just runs
        repo.marcarSincronizados(listOf("a", "b"))
        coVerify { dao.marcarSincronizados(listOf("a", "b")) }
    }

    @Test
    fun enviarConvierteElLoteADto() = runTest {
        val respuesta = SyncResponseDto(sincronizados = listOf("abc"), rechazados = emptyList())
        coEvery { api.sincronizar(any()) } returns respuesta

        assertEquals(respuesta, repo.enviar(listOf(prospecto)))
        coVerify { api.sincronizar(SyncRequestDto(listOf(prospecto.toDto()))) }
    }

    @Test
    fun datasetFicticioAusenteDevuelveCero() = runTest {
        every { context.assets.open("prospectos_ficticios.json") } throws FileNotFoundException()

        assertEquals(0, repo.cargarDatasetFicticio())
        coVerify(exactly = 0) { dao.insertar(any<List<ProspectoEntity>>()) }
    }

    @Test
    fun datasetFicticioSeInsertaComoPendiente() = runTest {
        val json = """
            [
              {"nombre":"Ana","email":"ana@example.com","telefono":"+56911111111","nivelEducativo":"MEDIA",
               "cursoId":1,"modalidad":"ONLINE","canalContacto":"EMAIL","observaciones":"x","extra":true},
              {"nombre":"Luis","email":"luis@example.com","telefono":"+56922222222","nivelEducativo":"POSTGRADO",
               "cursoId":2,"modalidad":"PRESENCIAL","canalContacto":"WHATSAPP"}
            ]
        """.trimIndent()
        every { context.assets.open("prospectos_ficticios.json") } answers { json.byteInputStream() }
        val insertados = slot<List<ProspectoEntity>>()
        coEvery { dao.insertar(capture(insertados)) } just runs

        assertEquals(2, repo.cargarDatasetFicticio())

        val (ana, luis) = insertados.captured
        assertEquals("Ana", ana.nombre)
        assertEquals("x", ana.observaciones)
        assertEquals(NivelEducativo.POSTGRADO, luis.nivelEducativo)
        assertEquals(CanalContacto.WHATSAPP, luis.canalContacto)
        assertNull(luis.observaciones)
        assertTrue(insertados.captured.all { it.estado == EstadoSync.PENDIENTE })
        assertTrue(ana.id != luis.id)
        assertEquals(TimeUnit.MINUTES.toMillis(1), ana.capturadoEn - luis.capturadoEn)
    }
}
