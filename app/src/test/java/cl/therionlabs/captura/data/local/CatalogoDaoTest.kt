package cl.therionlabs.captura.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogoDaoTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var dao: CatalogoDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.catalogoDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun observaAreasOrdenadasPorId() = runTest {
        dao.upsertAreas(listOf(AreaEntity(3, "C"), AreaEntity(1, "A"), AreaEntity(2, "B")))
        assertEquals(listOf(1, 2, 3), dao.observarAreas().first().map { it.id })
    }

    @Test
    fun observaSoloLosCursosDelArea() = runTest {
        dao.reemplazarCatalogo(
            areas = listOf(AreaEntity(1, "Salud"), AreaEntity(2, "Tecnología")),
            cursos = listOf(
                CursoEntity(11, 1, "Kinesiología"),
                CursoEntity(20, 2, "Programación"),
                CursoEntity(10, 1, "Enfermería"),
            ),
        )
        assertEquals(
            listOf(CursoEntity(10, 1, "Enfermería"), CursoEntity(11, 1, "Kinesiología")),
            dao.observarCursos(1).first(),
        )
        assertTrue(dao.observarCursos(99).first().isEmpty())
    }

    @Test
    fun reemplazarCatalogoActualizaRegistrosExistentes() = runTest {
        dao.reemplazarCatalogo(listOf(AreaEntity(1, "Salud")), listOf(CursoEntity(10, 1, "Enfermería")))
        dao.reemplazarCatalogo(
            listOf(AreaEntity(1, "Salud y bienestar"), AreaEntity(2, "Tecnología")),
            listOf(CursoEntity(10, 1, "Enfermería técnica"), CursoEntity(20, 2, "Programación")),
        )

        assertEquals(
            listOf(AreaEntity(1, "Salud y bienestar"), AreaEntity(2, "Tecnología")),
            dao.observarAreas().first(),
        )
        assertEquals(listOf(CursoEntity(10, 1, "Enfermería técnica")), dao.observarCursos(1).first())
    }

    @Test
    fun cursoConAreaInexistenteViolaLaLlaveForanea() = runTest {
        val error = runCatching { dao.upsertCursos(listOf(CursoEntity(10, 99, "Huérfano"))) }.exceptionOrNull()
        assertTrue(error is SQLiteConstraintException)
    }

    @Test
    fun callbackSiembraElCatalogoDesdeAssets() = runTest {
        val sembrada = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.SembrarCatalogo(context, Json { ignoreUnknownKeys = true }))
            .allowMainThreadQueries()
            .build()
        try {
            val catalogoDao = sembrada.catalogoDao()
            val areas = catalogoDao.observarAreas().first()
            assertTrue("El catálogo sembrado no tiene áreas", areas.isNotEmpty())
            areas.forEach { area ->
                assertTrue("El área ${area.nombre} no tiene cursos", catalogoDao.observarCursos(area.id).first().isNotEmpty())
            }
        } finally {
            sembrada.close()
        }
    }
}
