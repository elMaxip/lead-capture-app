package cl.therionlabs.captura.data.remote

import cl.therionlabs.captura.data.session.SessionManager
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AuthInterceptorTest {

    private val server = MockWebServer()
    private val sessionManager = mockk<SessionManager>()
    private val client = OkHttpClient.Builder().addInterceptor(AuthInterceptor(sessionManager)).build()

    @Before
    fun setUp() {
        server.start()
        every { sessionManager.limpiar() } just runs
    }

    @After
    fun tearDown() = server.close()

    private fun ejecutar(codigo: Int, configurar: Request.Builder.() -> Unit = {}): Int {
        server.enqueue(MockResponse.Builder().code(codigo).build())
        val request = Request.Builder().url(server.url("/api/x")).apply(configurar).build()
        return client.newCall(request).execute().use { it.code }
    }

    @Test
    fun agregaElTokenDeLaSesion() {
        every { sessionManager.token } returns "tok"
        ejecutar(200)
        assertEquals("Bearer tok", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun sinSesionNoAgregaCabecera() {
        every { sessionManager.token } returns null
        ejecutar(200)
        assertNull(server.takeRequest().headers["Authorization"])
    }

    @Test
    fun respetaUnaCabeceraExplicita() {
        every { sessionManager.token } returns "tok"
        ejecutar(200) { header("Authorization", "Bearer otro") }
        assertEquals("Bearer otro", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun un401ConLaSesionActualLaCierra() {
        every { sessionManager.token } returns "tok"
        assertEquals(401, ejecutar(401))
        verify { sessionManager.limpiar() }
    }

    @Test
    fun un401SinSesionNoLimpia() {
        every { sessionManager.token } returns null
        ejecutar(401)
        verify(exactly = 0) { sessionManager.limpiar() }
    }

    @Test
    fun un401DeUnaSesionYaReemplazadaNoLimpia() {
        every { sessionManager.token } returnsMany listOf("viejo", "nuevo")
        ejecutar(401)
        verify(exactly = 0) { sessionManager.limpiar() }
    }

    @Test
    fun otrosErroresNoCierranSesion() {
        every { sessionManager.token } returns "tok"
        ejecutar(403)
        ejecutar(500)
        verify(exactly = 0) { sessionManager.limpiar() }
    }
}
