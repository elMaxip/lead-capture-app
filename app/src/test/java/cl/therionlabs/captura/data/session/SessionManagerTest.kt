package cl.therionlabs.captura.data.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.therionlabs.captura.domain.model.Rol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionManagerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("sesion", Context.MODE_PRIVATE)
    private val ejemplo = Sesion("tok", "ana", "Ana Pérez", Rol.CAPTADOR)

    @Before
    fun setUp() = prefs.edit().clear().commit().let { }

    @Test
    fun sinDatosNoHaySesion() {
        val manager = SessionManager(context)
        assertNull(manager.sesion.value)
        assertNull(manager.token)
    }

    @Test
    fun guardarExponeLaSesionYLaPersiste() {
        val manager = SessionManager(context)
        manager.guardar(ejemplo)
        assertEquals(ejemplo, manager.sesion.value)
        assertEquals("tok", manager.token)
        // Una nueva instancia (p. ej. tras reiniciar la app) la recupera.
        assertEquals(ejemplo, SessionManager(context).sesion.value)
    }

    @Test
    fun limpiarBorraLaSesion() {
        val manager = SessionManager(context)
        manager.guardar(ejemplo)
        manager.limpiar()
        assertNull(manager.sesion.value)
        assertNull(SessionManager(context).sesion.value)
    }

    @Test
    fun rolDesconocidoSeTrataComoSinSesion() {
        prefs.edit().putString("token", "tok").putString("rol", "SUPERUSUARIO").commit()
        assertNull(SessionManager(context).sesion.value)
    }
}
