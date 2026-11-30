package cl.therionlabs.captura.ui.login

import cl.therionlabs.captura.R
import cl.therionlabs.captura.data.repository.AuthRepository
import cl.therionlabs.captura.data.session.Sesion
import cl.therionlabs.captura.domain.model.Rol
import cl.therionlabs.captura.testutil.MainDispatcherRule
import cl.therionlabs.captura.testutil.httpException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class LoginViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val authRepository = mockk<AuthRepository>()
    private val vm = LoginViewModel(authRepository)

    private fun completar() {
        vm.onUsernameChange("  captador1 ")
        vm.onPasswordChange("secreto")
    }

    @Test
    fun puedeIngresarRequiereUsuarioYClave() {
        assertFalse(LoginUiState().puedeIngresar)
        assertFalse(LoginUiState(username = "u").puedeIngresar)
        assertFalse(LoginUiState(username = "  ", password = "p").puedeIngresar)
        assertFalse(LoginUiState(username = "u", password = "p", cargando = true).puedeIngresar)
        assertTrue(LoginUiState(username = "u", password = "p").puedeIngresar)
    }

    @Test
    fun usuarioSeRecortaYEditarLimpiaElError() {
        vm.onUsernameChange("  ana  ")
        assertEquals("ana", vm.uiState.value.username)
    }

    @Test
    fun ingresarSinDatosNoLlamaAlRepositorio() {
        vm.ingresar()
        coVerify(exactly = 0) { authRepository.iniciarSesion(any(), any()) }
    }

    @Test
    fun ingresoExitoso() {
        coEvery { authRepository.iniciarSesion("captador1", "secreto") } returns
            Sesion("tok", "captador1", "Ana", Rol.CAPTADOR)
        completar()
        vm.ingresar()

        val estado = vm.uiState.value
        assertFalse(estado.cargando)
        assertNull(estado.error)
        assertEquals("secreto", estado.password)
    }

    @Test
    fun credencialesInvalidas() = verificarError(httpException(401), R.string.login_error_credenciales)

    @Test
    fun errorDelServidor() = verificarError(httpException(500), R.string.login_error_servidor)

    @Test
    fun sinConexion() = verificarError(IOException("sin red"), R.string.login_error_conexion)

    @Test
    fun errorInesperado() = verificarError(IllegalStateException("Rol desconocido"), R.string.login_error_servidor)

    private fun verificarError(error: Throwable, esperado: Int) {
        coEvery { authRepository.iniciarSesion(any(), any()) } throws error
        completar()
        vm.ingresar()

        val estado = vm.uiState.value
        assertFalse(estado.cargando)
        assertEquals(esperado, estado.error)
        assertEquals("", estado.password)
        assertEquals("captador1", estado.username)

        vm.onPasswordChange("otra")
        assertNull(vm.uiState.value.error)
    }
}
