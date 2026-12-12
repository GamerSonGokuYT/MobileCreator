package app.mcreatormobile.workspace

import app.mcreatormobile.core.ErrorCode
import app.mcreatormobile.core.Field
import app.mcreatormobile.core.ValidationException
import app.mcreatormobile.generators.GeneratorRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkspaceManagerTest {
    private var time = 1_000L
    private var counter = 0
    private fun manager(): WorkspaceManager {
        val base = Files.createTempDirectory("ws").toFile()
        return WorkspaceManager(base.resolve("w"), base.resolve("b"), GeneratorRegistry.builtIn(),
            clock = { time++ }, idFactory = { "id-${counter++}" })
    }

    private val draft = WorkspaceDraft(
        name = "Test Mod", modId = "test_mod", packageName = "com.example.testmod", generatorId = "neoforge-26.3",
    )

    @Test fun createListLoad() {
        val m = manager()
        val meta = m.create(draft)
        assertEquals(meta, m.load(meta.id))
        assertEquals(listOf(meta.id), m.list().map { it.id })
        assertTrue(m.dir(meta.id).resolve("elements").isDirectory)
    }

    @Test fun workspaceOfARemovedGeneratorMovesToItsReplacement() {
        val m = manager()
        val meta = m.create(draft)
        m.dir(meta.id).resolve("workspace.json").let { f -> f.writeText(f.readText().replace("neoforge-26.3", "neoforge-1.21.8")) }
        assertEquals("neoforge-1.21.1", m.load(meta.id).generatorId)
        assertEquals("neoforge-1.21.1", m.list().single().meta!!.generatorId)
    }

    @Test fun validationReportsFields() {
        val m = manager()
        val e = assertFailsWith<ValidationException> {
            m.create(draft.copy(name = " ", modId = "Bad Id", packageName = "x", generatorId = "zzz"))
        }
        assertEquals(ErrorCode.REQUIRED, e.errors[Field.NAME])
        assertEquals(ErrorCode.INVALID_MOD_ID, e.errors[Field.MOD_ID])
        assertEquals(ErrorCode.INVALID_PACKAGE, e.errors[Field.PACKAGE])
        assertEquals(ErrorCode.UNKNOWN_GENERATOR, e.errors[Field.GENERATOR])
        assertTrue(m.list().isEmpty())
    }

    @Test fun renameAndUpdateKeepIdentity() {
        val m = manager()
        val meta = m.create(draft)
        val r = m.rename(meta.id, "Renamed")
        assertEquals("Renamed", r.name)
        assertEquals(meta.id, r.id)
        assertEquals(meta.createdAt, r.createdAt)
        val u = m.update(meta.id, r.toDraft().copy(generatorId = "neoforge-1.21.1"))
        assertEquals("neoforge-1.21.1", m.load(meta.id).generatorId)
        assertTrue(u.updatedAt > r.updatedAt)
    }

    @Test fun changingTheGeneratorKeepsABackupOfTheOldState() {
        val m = manager()
        val meta = m.create(draft)
        val before = m.listBackups(meta.id).size
        m.update(meta.id, meta.toDraft().copy(name = "Only a rename"))
        assertEquals(before, m.listBackups(meta.id).size)
        val other = if (meta.generatorId == "neoforge-26.3") "neoforge-1.21.1" else "neoforge-26.3"
        m.update(meta.id, meta.toDraft().copy(generatorId = other))
        assertEquals(before + 1, m.listBackups(meta.id).size)
    }

    @Test fun duplicateIsIndependent() {
        val m = manager()
        val a = m.create(draft)
        m.dir(a.id).resolve("elements/x.json").writeText("{}")
        val b = m.duplicate(a.id, "Test Mod (copy)")
        assertNotEquals(a.id, b.id)
        m.dir(b.id).resolve("elements/x.json").writeText("changed")
        assertEquals("{}", m.dir(a.id).resolve("elements/x.json").readText())
    }

    @Test fun deleteRemovesWorkspaceAndBackups() {
        val m = manager()
        val a = m.create(draft)
        m.backup(a.id)
        m.delete(a.id)
        assertTrue(m.list().isEmpty())
        assertTrue(m.listBackups(a.id).isEmpty())
    }

    @Test fun backupAndRestore() {
        val m = manager()
        val a = m.create(draft)
        m.dir(a.id).resolve("elements/x.json").writeText("v1")
        val b = m.backup(a.id)
        m.dir(a.id).resolve("elements/x.json").writeText("v2")
        m.rename(a.id, "Changed")
        m.restore(a.id, b.file)
        assertEquals("v1", m.dir(a.id).resolve("elements/x.json").readText())
        assertEquals("Test Mod", m.load(a.id).name)
        assertTrue(m.listBackups(a.id).size >= 2) // original + safety backup
    }

    @Test fun backupsArePruned() {
        val base = Files.createTempDirectory("ws").toFile()
        var t = 1L
        val m = WorkspaceManager(base.resolve("w"), base.resolve("b"), GeneratorRegistry.builtIn(),
            clock = { t++ }, idFactory = { "id-x" }, maxBackups = 3)
        val a = m.create(draft)
        repeat(6) { m.backup(a.id) }
        assertEquals(3, m.listBackups(a.id).size)
    }

    @Test fun exportImportRoundTripCreatesNewWorkspace() {
        val m = manager()
        val a = m.create(draft)
        m.dir(a.id).resolve("elements/x.json").writeText("data")
        val out = ByteArrayOutputStream()
        m.exportTo(a.id, out)
        val imported = m.importFrom(ByteArrayInputStream(out.toByteArray()))
        assertNotEquals(a.id, imported.id)
        assertEquals("data", m.dir(imported.id).resolve("elements/x.json").readText())
        assertEquals(2, m.list().size)
    }

    @Test fun corruptMetadataRecoversFromBak() {
        val m = manager()
        val a = m.create(draft)
        m.rename(a.id, "Second")                       // creates .bak with the first version
        m.dir(a.id).resolve("workspace.json").writeText("{ not json")
        val entry = m.list().single()
        assertEquals("Test Mod", entry.meta!!.name)
        assertNull(entry.error)
    }

    @Test fun unreadableWorkspaceIsListedNotLost() {
        val m = manager()
        val a = m.create(draft)
        m.dir(a.id).resolve("workspace.json").writeText("garbage")
        m.dir(a.id).resolve("workspace.json.bak").delete()
        val e = m.list().single()
        assertNull(e.meta)
        assertTrue(m.dir(a.id).isDirectory) // files are still there
    }
}
