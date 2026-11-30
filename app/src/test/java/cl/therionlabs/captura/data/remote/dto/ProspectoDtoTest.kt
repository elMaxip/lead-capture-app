package cl.therionlabs.captura.data.remote.dto

import cl.therionlabs.captura.data.local.ProspectoEntity
import cl.therionlabs.captura.domain.model.CanalContacto
import cl.therionlabs.captura.domain.model.EstadoSync
import cl.therionlabs.captura.domain.model.Modalidad
import cl.therionlabs.captura.domain.model.NivelEducativo
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class ProspectoDtoTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun entityADtoUsaNombresDeEnumYFechaIso() {
        val capturado = Instant.parse("2026-11-01T12:30:45.123Z")
        val entity = ProspectoEntity(
            id = "abc",
            nombre = "Camila",
            email = "c@example.com",
            telefono = "+56912345678",
            nivelEducativo = NivelEducativo.TECNICO_PROFESIONAL,
            cursoId = 7,
            modalidad = Modalidad.PRESENCIAL,
            canalContacto = CanalContacto.TELEFONO,
            observaciones = "obs",
            capturadoEn = capturado.toEpochMilli(),
            estado = EstadoSync.PENDIENTE,
        )

        assertEquals(
            ProspectoDto(
                id = "abc",
                nombre = "Camila",
                email = "c@example.com",
                telefono = "+56912345678",
                nivelEducativo = "TECNICO_PROFESIONAL",
                cursoId = 7,
                modalidad = "PRESENCIAL",
                canalContacto = "TELEFONO",
                observaciones = "obs",
                capturadoEn = "2026-11-01T12:30:45.123Z",
            ),
            entity.toDto(),
        )
    }

    @Test
    fun respuestaDeSyncSeDeserializa() {
        val texto = """
            {"sincronizados":["a","b"],
             "rechazados":[{"id":"c","errores":{"email":"Correo inválido"}}],
             "otroCampo":1}
        """
        assertEquals(
            SyncResponseDto(
                sincronizados = listOf("a", "b"),
                rechazados = listOf(RechazadoDto("c", mapOf("email" to "Correo inválido"))),
            ),
            json.decodeFromString<SyncResponseDto>(texto),
        )
    }

    @Test
    fun loginResponseSeDeserializa() {
        val texto = """{"token":"t","usuario":{"username":"ana","nombre":"Ana","rol":"CAPTADOR"}}"""
        assertEquals(
            LoginResponseDto("t", UsuarioDto("ana", "Ana", "CAPTADOR")),
            json.decodeFromString<LoginResponseDto>(texto),
        )
    }
}
