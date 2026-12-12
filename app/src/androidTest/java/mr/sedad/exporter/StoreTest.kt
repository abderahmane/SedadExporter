package mr.sedad.exporter

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Test
import org.junit.Assert.*

class StoreTest {
    @Test fun testHundredAndDuplicates() {
        val store=TransactionStore.get(ApplicationProvider.getApplicationContext<Context>())
        // Only run on a dedicated emulator/test installation: this test clears its data.
        store.clearAll()
        try {
            val base=TransactionParser.parse("Référence: TEST-1\nDate: 12/12/2026\nType: Transfert\nMontant: 100 MRU")!!
            for(i in 1..100) store.collect(base.copy(id=java.util.UUID.randomUUID().toString(),reference="TEST-$i"))
            assertEquals(100,store.all().size)
            store.collect(base.copy(id=java.util.UUID.randomUUID().toString()))
            assertEquals(100,store.all().size); assertEquals(1,store.duplicates())
            store.collect(base.copy(id=java.util.UUID.randomUUID().toString(),montant="200"))
            assertEquals(101,store.all().size)
            assertTrue(store.all().filter { it.reference=="TEST-1" }.all { it.possibleDuplicate })
            store.clearAll(); assertEquals(0,store.all().size); assertEquals(0,store.duplicates())
        } finally { store.clearAll() }
    }
}
