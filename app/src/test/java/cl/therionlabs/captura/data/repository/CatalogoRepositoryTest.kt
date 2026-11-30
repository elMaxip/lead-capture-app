package cl.therionlabs.captura.data.repository

import cl.therionlabs.captura.data.local.AreaEntity
import cl.therionlabs.captura.data.local.CatalogoDao
import cl.therionlabs.captura.data.local.CursoEntity
import cl.therionlabs.captura.data.remote.ApiService
import cl.therionlabs.captura.data.remote.dto.AreaDto
import cl.therionlabs.captura.data.remote.dto.CatalogoDto
import cl.therionlabs.captura.data.remote.dto.CursoDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CatalogoRepositoryTest {

    private val dao = mockk<CatalogoDao>()
    private val api = mockk<ApiService>()
    private val repo = CatalogoRepository(dao, api)

    @Test
    fun refrescarAplanaElCatalogoYLoReemplaza() = runTest {
        coEvery { api.obtenerCatalogo() } returns CatalogoDto(
            listOf(
                AreaDto(1, "Salud", listOf(CursoDto(10, "Enfermería"), CursoDto(11, "Kinesiología"))),
                AreaDto(2, "Tecnología", listOf(CursoDto(20, "Programación"))),
                AreaDto(3, "Vacía", emptyList()),
            ),
        )
        coEvery { dao.reemplazarCatalogo(any(), any()) } just runs

        repo.refrescar()

        coVerify {
            dao.reemplazarCatalogo(
                listOf(AreaEntity(1, "Salud"), AreaEntity(2, "Tecnología"), AreaEntity(3, "Vacía")),
                listOf(
                    CursoEntity(10, 1, "Enfermería"),
                    CursoEntity(11, 1, "Kinesiología"),
                    CursoEntity(20, 2, "Programación"),
                ),
            )
        }
    }
}
