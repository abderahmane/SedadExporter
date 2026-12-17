package mr.sedad.exporter

import androidx.test.core.app.ApplicationProvider
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import org.json.JSONException
import org.json.JSONObject
import java.io.StringWriter
import java.util.UUID
import org.junit.Test
import org.junit.Assert.*

class StoreTest {
    private val context:Context get()=ApplicationProvider.getApplicationContext()
    private fun withDatabase(test:(String,TransactionStore)->Unit) {
        val name="sedad-storage-test-${UUID.randomUUID()}.db"
        val store=TransactionStore.isolated(context,name)
        try { test(name,store) } finally { store.close(); context.deleteDatabase(name) }
    }

    @Test fun freshDatabaseCanOpenReadAndCheckSecurity() = withDatabase { _,store ->
        val result=store.verifyStorage()
        assertTrue(result.rows.isEmpty())
        assertEquals(0,result.duplicates)
        assertEquals(1L,store.writableDatabase.compileStatement("PRAGMA secure_delete").use { it.simpleQueryForLong() })
    }

    @Test fun hundredTransactionsDedupPersistenceReviewAndCsv() = withDatabase { name,store ->
        val base=TransactionParser.parse("Référence: TEST-1\nDate: 12/12/2026\nType: Transfert\nMontant: 100 MRU")!!
        for(i in 1..100) store.collect(base.copy(id=UUID.randomUUID().toString(),reference="TEST-$i"))
        assertEquals(100,store.snapshot().rows.size)
        store.collect(base.copy(id=UUID.randomUUID().toString()))
        assertEquals(100,store.all().size)
        assertEquals(1,store.duplicates())
        store.close()
        val reopened=TransactionStore.isolated(context,name)
        try {
            assertEquals(100,reopened.verifyStorage().rows.size)
            assertEquals(1,reopened.duplicates())
            val row=reopened.all().first { it.reference=="TEST-100" }
            reopened.save(row.copy(beneficiaire="Nom \"Test\"; أحمد",reviewed=true))
            assertEquals("Nom \"Test\"; أحمد",reopened.all().first { it.id==row.id }.beneficiaire)
            val csv=StringWriter()
            assertEquals(100,CsvExporter.write(csv,reopened.all()))
            assertTrue(csv.toString().startsWith("\uFEFFreference;"))
            assertTrue(csv.toString().contains("\"Nom \"\"Test\"\"; أحمد\""))
            assertEquals(101,csv.toString().split("\r\n").count { it.isNotEmpty() })
            reopened.collect(base.copy(id=UUID.randomUUID().toString(),montant="200"))
            assertEquals(101,reopened.all().size)
            assertTrue(reopened.all().filter { it.reference=="TEST-1" }.all { it.possibleDuplicate })
            reopened.delete(row.id)
            assertEquals(100,reopened.all().size)
            reopened.clearAll()
            assertEquals(0,reopened.verifyStorage().rows.size)
            assertEquals(0,reopened.duplicates())
        } finally { reopened.close() }
    }

    @Test fun existingVersionOneDataIsNotRecreatedOrDiscarded() = withDatabase { name,store ->
        // Build a v1 fixture using the exact pre-fix schema and JSON data layout.
        val old=Transaction(reference="LEGACY-1",montant="123.50",raw="Historique fictif",
            collectedAt=42,confidence=mapOf("montant" to "ELEVE"))
        context.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { db ->
            db.execSQL("CREATE TABLE transactions (id TEXT PRIMARY KEY NOT NULL, reference TEXT NOT NULL, collected_at INTEGER NOT NULL, data TEXT NOT NULL)")
            db.execSQL("CREATE INDEX transactions_reference ON transactions(reference)")
            db.execSQL("CREATE TABLE metadata (id INTEGER PRIMARY KEY CHECK(id=1), duplicates INTEGER NOT NULL)")
            db.execSQL("INSERT INTO metadata VALUES (1,7)")
            val json=JSONObject().apply {
                put("id",old.id); put("fields",JSONObject(old.fields())); put("originalDate",old.originalDate)
                put("source",old.source); put("raw",old.raw); put("rawOcr",old.rawOcr)
                put("collectedAt",old.collectedAt); put("confidence",JSONObject(old.confidence))
                put("possibleDuplicate",old.possibleDuplicate); put("reviewed",old.reviewed)
            }
            db.insertOrThrow("transactions",null,ContentValues().apply {
                put("id",old.id); put("reference",old.reference); put("collected_at",old.collectedAt); put("data",json.toString())
            })
            db.version=1
        }
        val checked=store.verifyStorage()
        assertEquals(listOf(old),checked.rows)
        assertEquals(7,checked.duplicates)
        assertEquals(1,store.writableDatabase.version)
        store.collect(Transaction(reference="NEW-2",montant="200"))
        assertEquals(2,store.all().size)
        assertEquals(old,store.all().first { it.id==old.id })
    }

    @Test fun corruptStorageIsNotDeletedAutomatically() = withDatabase { name,store ->
        val file=context.getDatabasePath(name)
        val parent=requireNotNull(file.parentFile)
        check(parent.isDirectory || parent.mkdirs())
        val original=ByteArray(4096) { 0x55.toByte() }
        file.writeBytes(original)
        try {
            store.verifyStorage()
            fail("Invalid database unexpectedly opened")
        } catch (_:SQLiteException) {
            // The opening error is expected; the file must be kept for recovery.
        }
        assertTrue(file.isFile)
        assertArrayEquals(original,file.readBytes())
    }

    @Test fun safeDiagnosticCodesDoNotExposeExceptionMessages() {
        val marker="PRIVATE-FIXTURE-123456"
        val cases=listOf(
            SQLiteFullException(marker) to "DB-FULL",
            SQLiteDatabaseCorruptException(marker) to "DB-CORRUPT",
            SQLiteReadOnlyDatabaseException(marker) to "DB-READONLY",
            SQLiteException(marker) to "DB-SQL",
            JSONException(marker) to "DB-DATA",
            IllegalStateException(marker) to "APP-ERROR"
        )
        cases.forEach { (error,code) ->
            val diagnosis=StorageDiagnostics.describe(error)
            assertEquals(code,diagnosis.code)
            assertFalse(diagnosis.display().contains(marker))
        }
    }
}
