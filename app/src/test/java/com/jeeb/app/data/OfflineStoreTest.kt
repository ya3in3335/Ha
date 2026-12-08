package com.jeeb.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import com.jeeb.app.data.local.ItemEntity
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.local.ListEntity
import com.jeeb.app.data.remote.FieldCodec
import com.jeeb.app.data.sync.LocalMutations
import com.jeeb.app.data.sync.SyncScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies the offline store: edits land in Room instantly together with an outbox entry
 * (atomically), and survive until the server acknowledges them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OfflineStoreTest {
    private lateinit var db: JeebDatabase
    private lateinit var mutations: LocalMutations

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, JeebDatabase::class.java).allowMainThreadQueries().build()
        mutations = LocalMutations(db, SyncScheduler(ctx))
    }

    @After fun tearDown() = db.close()

    private fun list(id: String, archived: Boolean = false) = ListEntity(
        id, "ws", "مشتريات الغد", "", "", "u1", 1, null, "open", archived, listOf("b1"), 1, 1, true,
    )

    private fun item(id: String, listId: String, archived: Boolean = false) = ItemEntity(
        id, "ws", listId, "ماء", "", 20.0, "حبة", "b1", "", "normal", "not_ordered", 0.0, "u1", 1, "u1", 1, null, null, archived, 1, true,
    )

    @Test fun `local edit and outbox entry are written together`() = runBlocking<Unit> {
        mutations.record("ws", "list", "L1", "workspaces/ws/lists/L1", LocalMutations.Op.CREATE, mapOf("title" to "مشتريات الغد")) {
            db.listDao().upsert(list("L1"))
        }
        assertThat(db.listDao().get("L1")?.pendingSync).isTrue()
        val ops = db.pendingOpDao().next(10)
        assertThat(ops).hasSize(1)
        assertThat(FieldCodec.decode(ops[0].fieldsJson)["title"]).isEqualTo("مشتريات الغد")
        assertThat(db.pendingOpDao().pendingEntityIds()).containsExactly("L1")
    }

    @Test fun `failed local apply rolls back the outbox entry`() = runBlocking<Unit> {
        runCatching {
            mutations.record("ws", "list", "L2", "workspaces/ws/lists/L2", LocalMutations.Op.CREATE) { error("boom") }
        }
        assertThat(db.pendingOpDao().next(10)).isEmpty()
    }

    @Test fun `previously loaded lists and items stay readable offline`() = runBlocking<Unit> {
        db.listDao().upsertAll(listOf(list("L1"), list("L2", archived = true)))
        db.itemDao().upsertAll(listOf(item("i1", "L1"), item("i2", "L1"), item("i3", "L2", archived = true)))
        assertThat(db.listDao().observeActive("ws").first().map { it.id }).containsExactly("L1")
        assertThat(db.itemDao().observeByList("L2").first().map { it.id }).containsExactly("i3")
        assertThat(db.itemDao().observeActive("ws").first()).hasSize(2)
    }

    @Test fun `archiving a list hides its items from active views`() = runBlocking<Unit> {
        db.itemDao().upsertAll(listOf(item("i1", "L1"), item("i2", "L1")))
        db.itemDao().setListArchived("L1", true)
        assertThat(db.itemDao().observeActive("ws").first()).isEmpty()
        assertThat(db.itemDao().observeByList("L1").first()).hasSize(2)
    }

    @Test fun `outbox is FIFO`() = runBlocking<Unit> {
        listOf("A", "B", "C").forEach { id ->
            mutations.record("ws", "item", id, "p/$id", LocalMutations.Op.UPDATE, mapOf("x" to 1L)) {}
        }
        assertThat(db.pendingOpDao().next(10).map { it.entityId }).containsExactly("A", "B", "C").inOrder()
    }
}
