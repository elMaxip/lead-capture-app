package cl.therionlabs.captura.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.therionlabs.captura.domain.model.CanalContacto
import cl.therionlabs.captura.domain.model.EstadoSync
import cl.therionlabs.captura.domain.model.Modalidad
import cl.therionlabs.captura.domain.model.NivelEducativo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProspectoDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: ProspectoDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.prospectoDao()
    }

    @After
    fun tearDown() = db.close()

    private fun prospecto(id: String, capturadoEn: Long, estado: EstadoSync = EstadoSync.PENDIENTE) =
        ProspectoEntity(
            id = id,
            nombre = "Prospecto $id",
            email = "$id@example.com",
            telefono = "+56912345678",
            nivelEducativo = NivelEducativo.UNIVERSITARIA,
            cursoId = 1,
            modalidad = Modalidad.ONLINE,
            canalContacto = CanalContacto.WHATSAPP,
            observaciones = null,
            capturadoEn = capturadoEn,
            estado = estado,
        )

    @Test
    fun guardaYLeeTodosLosCamposIncluyendoEnums() = runTest {
        val p = prospecto("a", 100).copy(
            nivelEducativo = NivelEducativo.TECNICO_PROFESIONAL,
            modalidad = Modalidad.PRESENCIAL,
            canalContacto = CanalContacto.TELEFONO,
            observaciones = "Llamar en la tarde",
        )
        dao.insertar(p)
        assertEquals(listOf(p), dao.pendientes())
    }

    @Test
    fun pendientesExcluyeSincronizadosYOrdenaPorFecha() = runTest {
        dao.insertar(
            listOf(
                prospecto("tarde", 300),
                prospecto("listo", 50, EstadoSync.SINCRONIZADO),
                prospecto("temprano", 100),
                prospecto("medio", 200),
            ),
        )
        assertEquals(listOf("temprano", "medio", "tarde"), dao.pendientes().map { it.id })
    }

    @Test
    fun observarPendientesCuentaSoloPendientes() = runTest {
        assertEquals(0, dao.observarPendientes().first())
        dao.insertar(listOf(prospecto("a", 1), prospecto("b", 2), prospecto("c", 3, EstadoSync.SINCRONIZADO)))
        assertEquals(2, dao.observarPendientes().first())
    }

    @Test
    fun marcarSincronizadosSoloAfectaLosIdsIndicados() = runTest {
        dao.insertar(listOf(prospecto("a", 1), prospecto("b", 2), prospecto("c", 3)))

        dao.marcarSincronizados(listOf("a", "c", "inexistente"))

        assertEquals(listOf("b"), dao.pendientes().map { it.id })
        assertEquals(1, dao.observarPendientes().first())
    }

    @Test
    fun insertarIdDuplicadoFalla() = runTest {
        dao.insertar(prospecto("a", 1))
        val error = runCatching { dao.insertar(prospecto("a", 2)) }.exceptionOrNull()
        assertTrue(error is android.database.sqlite.SQLiteConstraintException)
    }
}
