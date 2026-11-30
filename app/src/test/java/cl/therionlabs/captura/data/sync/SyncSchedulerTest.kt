package cl.therionlabs.captura.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncSchedulerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(context)

    @Test
    fun programaTrabajoUnicoQueRequiereRed() {
        SyncScheduler(context).programar()

        val trabajos = WorkManager.getInstance(context).getWorkInfosForUniqueWork("sync_prospectos").get()
        val trabajo = trabajos.single()
        assertEquals(WorkInfo.State.ENQUEUED, trabajo.state)
        assertEquals(NetworkType.CONNECTED, trabajo.constraints.requiredNetworkType)
    }

    @Test
    fun programarDosVecesEncadenaEnLugarDeDuplicar() {
        val scheduler = SyncScheduler(context)
        scheduler.programar()
        scheduler.programar()

        val trabajos = WorkManager.getInstance(context).getWorkInfosForUniqueWork("sync_prospectos").get()
        // APPEND_OR_REPLACE: el segundo queda bloqueado esperando al primero.
        assertEquals(2, trabajos.size)
        assertEquals(setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED), trabajos.map { it.state }.toSet())
    }
}
