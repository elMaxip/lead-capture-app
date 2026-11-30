package cl.therionlabs.captura.data.repository

import cl.therionlabs.captura.data.remote.ApiService
import cl.therionlabs.captura.data.remote.dto.LoginRequestDto
import cl.therionlabs.captura.data.remote.dto.LoginResponseDto
import cl.therionlabs.captura.data.remote.dto.UsuarioDto
import cl.therionlabs.captura.data.session.Sesion
import cl.therionlabs.captura.data.session.SessionManager
import cl.therionlabs.captura.data.sync.SyncScheduler
import cl.therionlabs.captura.domain.model.Rol
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class AuthRepositoryTest {

    private val api = mockk<ApiService>()
    private val sessionManager = mockk<SessionManager>()
    private val syncScheduler = mockk<SyncScheduler>()
    private val repo = AuthRepository(api, sessionManager, syncScheduler)

    @Before
    fun setUp() {
        every { sessionManager.guardar(any()) } just runs
        every { sessionManager.limpiar() } just runs
        every { syncScheduler.programar() } just runs
    }

    private fun respuesta(rol: String) = LoginResponseDto("tok-123", UsuarioDto("ana", "Ana Pérez", rol))

    @Test
    fun loginCaptadorGuardaSesionYProgramaSync() = runTest {
        coEvery { api.iniciarSesion(LoginRequestDto("ana", "clave")) } returns respuesta("CAPTADOR")

        val sesion = repo.iniciarSesion("  ana ", "clave")

        val esperada = Sesion("tok-123", "ana", "Ana Pérez", Rol.CAPTADOR)
        assertEquals(esperada, sesion)
        verify { sessionManager.guardar(esperada) }
        verify { syncScheduler.programar() }
    }

    @Test
    fun loginAdministrativoNoProgramaSync() = runTest {
        coEvery { api.iniciarSesion(any()) } returns respuesta("ADMINISTRATIVO")

        val sesion = repo.iniciarSesion("ana", "clave")

        assertEquals(Rol.ADMINISTRATIVO, sesion.rol)
        verify(exactly = 0) { syncScheduler.programar() }
    }

    @Test
    fun rolDesconocidoFallaSinGuardarSesion() = runTest {
        coEvery { api.iniciarSesion(any()) } returns respuesta("SUPERUSUARIO")

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { repo.iniciarSesion("ana", "clave") }
        }
        verify(exactly = 0) { sessionManager.guardar(any()) }
    }

    @Test
    fun cerrarSesionLimpiaYAvisaAlServidor() {
        every { sessionManager.token } returns "tok-123"
        coEvery { api.cerrarSesion(any()) } returns Unit

        repo.cerrarSesion()

        verify { sessionManager.limpiar() }
        coVerify(timeout = 2_000) { api.cerrarSesion("Bearer tok-123") }
    }

    @Test
    fun cerrarSesionSinTokenNoHaceNada() {
        every { sessionManager.token } returns null

        repo.cerrarSesion()

        verify(exactly = 0) { sessionManager.limpiar() }
        coVerify(exactly = 0) { api.cerrarSesion(any()) }
    }
}
