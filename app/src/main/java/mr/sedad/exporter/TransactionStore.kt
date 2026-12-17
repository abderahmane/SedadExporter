package mr.sedad.exporter

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

class TransactionStore private constructor(context:Context, name:String):SQLiteOpenHelper(
    context, name, null, 1,
    // Do not let the default corruption handler delete transaction history automatically.
    DatabaseErrorHandler { _ -> }
) {
    data class Snapshot(val rows:List<Transaction>, val duplicates:Int)
    companion object {
        @Volatile private var instance:TransactionStore?=null
        fun get(context:Context):TransactionStore = instance ?: synchronized(this) { instance ?: TransactionStore(context.applicationContext,"transactions.db").also { instance=it } }
        // Separate file, never the production database. Used by Android instrumentation.
        internal fun isolated(context:Context,name:String):TransactionStore {
            require(name.startsWith("sedad-storage-test-") && name.endsWith(".db"))
            return TransactionStore(context.applicationContext,name)
        }
    }
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE transactions (id TEXT PRIMARY KEY NOT NULL, reference TEXT NOT NULL, collected_at INTEGER NOT NULL, data TEXT NOT NULL)")
        db.execSQL("CREATE INDEX transactions_reference ON transactions(reference)")
        db.execSQL("CREATE TABLE metadata (id INTEGER PRIMARY KEY CHECK(id=1), duplicates INTEGER NOT NULL)")
        db.execSQL("INSERT INTO metadata VALUES (1,0)")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) { error("Migration non définie") }
    override fun onConfigure(db:SQLiteDatabase) {
        super.onConfigure(db)
        if (db.isReadOnly) return // Allow reading/exporting an existing read-only database.
        // Access to the store is synchronized; one connection also keeps secure_delete
        // consistent across reads/writes. The schema and filename are unchanged.
        db.disableWriteAheadLogging()
        // This PRAGMA returns a numeric row. execSQL() is only for non-result SQL.
        val enabled = db.compileStatement("PRAGMA secure_delete=ON").use { it.simpleQueryForLong() }
        if (enabled != 1L) throw StorageConfigurationException()
    }
    @Synchronized fun snapshot():Snapshot {
        val db=writableDatabase // Fail before arming collection if the DB cannot be opened for writing.
        if (db.isReadOnly) throw android.database.sqlite.SQLiteReadOnlyDatabaseException()
        return Snapshot(all(),duplicates())
    }
    @Synchronized fun verifyStorage():Snapshot {
        val result=snapshot()
        val enabled=writableDatabase.compileStatement("PRAGMA secure_delete").use { it.simpleQueryForLong() }
        if (enabled != 1L) throw StorageConfigurationException()
        // A non-destructive integrity check, with no raw SQLite output in the UI.
        val ok=writableDatabase.rawQuery("PRAGMA quick_check",null).use { c ->
            c.moveToFirst() && c.getString(0)=="ok" && !c.moveToNext()
        }
        if (!ok) throw android.database.sqlite.SQLiteDatabaseCorruptException()
        return result
    }
    private fun encode(t:Transaction):String = JSONObject().apply {
        put("id",t.id); put("fields",JSONObject(t.fields())); put("originalDate",t.originalDate); put("source",t.source)
        put("raw",t.raw); put("rawOcr",t.rawOcr); put("collectedAt",t.collectedAt); put("confidence",JSONObject(t.confidence)); put("possibleDuplicate",t.possibleDuplicate); put("reviewed",t.reviewed)
    }.toString()
    private fun map(o:JSONObject):Map<String,String> = o.keys().asSequence().associateWith { o.optString(it) }
    private fun decode(s:String):Transaction { val o=JSONObject(s); return Transaction(id=o.getString("id"), originalDate=o.optString("originalDate"), source=o.getString("source"), raw=o.optString("raw"), rawOcr=o.optString("rawOcr"), collectedAt=o.getLong("collectedAt"), confidence=map(o.getJSONObject("confidence")), possibleDuplicate=o.optBoolean("possibleDuplicate"), reviewed=o.optBoolean("reviewed")).withFields(map(o.getJSONObject("fields"))) }
    @Synchronized fun all():List<Transaction> = readableDatabase.rawQuery("SELECT data FROM transactions ORDER BY collected_at,id",null).use { c -> buildList { while(c.moveToNext()) add(decode(c.getString(0))) } }
    private fun write(db:SQLiteDatabase,t:Transaction) { db.insertWithOnConflict("transactions",null,ContentValues().apply { put("id",t.id); put("reference",t.reference); put("collected_at",t.collectedAt); put("data",encode(t)) },SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) } }
    @Synchronized fun collect(t:Transaction, visitId:String?=null):String {
        val db=writableDatabase; db.beginTransaction()
        try {
            val all=all(); val exact=all.filter { Dedup.sameReference(it,t) }; val compatible=exact.filter { !Dedup.conflict(it,t) }
            // OCR can enrich a matching reference only within the same current visit; otherwise retain the uncertain capture.
            val match=if(exact.size==1 && compatible.size==1 && ((t.source!="OCR" && compatible[0].source!="OCR") || (t.source=="OCR" && compatible[0].id==visitId && compatible[0].source!="OCR"))) compatible[0] else null
            val visited=all.firstOrNull { it.id==visitId && it.reference.isBlank() && t.reference.isBlank() && it.fields()==t.fields() && it.raw==t.raw && it.rawOcr==t.rawOcr }
            val result=when {
                match!=null -> { write(db,Dedup.merge(match,t)); db.execSQL("UPDATE metadata SET duplicates=duplicates+1 WHERE id=1"); match.id }
                visited!=null -> visited.id
                else -> {
                    val possible=all.filter { Dedup.possible(it,t) || (it.reference.isBlank() && t.reference.isBlank() && (it.type.isBlank() || t.type.isBlank()) && it.date==t.date && it.montant==t.montant) }
                    possible.forEach { write(db,it.copy(possibleDuplicate=true)) }
                    write(db,t.copy(possibleDuplicate=possible.isNotEmpty() || t.reference.isBlank())); t.id
                }
            }; db.setTransactionSuccessful(); return result
        } finally { db.endTransaction() }
    }
    @Synchronized fun save(t:Transaction, confirmedDistinct:Boolean=false) { val db=writableDatabase; db.beginTransaction(); try { val existing=all(); check(existing.any { it.id==t.id }); val collisions=existing.filter { it.id!=t.id && Dedup.possible(it,t) }; collisions.forEach { write(db,it.copy(possibleDuplicate=true)) }; write(db,t.copy(possibleDuplicate=!confirmedDistinct && (t.possibleDuplicate || collisions.isNotEmpty()))); db.setTransactionSuccessful() } finally { db.endTransaction() } }
    @Synchronized fun duplicates():Int = readableDatabase.rawQuery("SELECT duplicates FROM metadata WHERE id=1",null).use { if (!it.moveToFirst()) throw StorageConfigurationException(); it.getInt(0) }
    @Synchronized fun delete(id:String) { writableDatabase.delete("transactions","id=?",arrayOf(id)) }
    @Synchronized fun clearAll() { val db=writableDatabase; db.beginTransaction(); try { db.delete("transactions",null,null); db.execSQL("UPDATE metadata SET duplicates=0 WHERE id=1"); db.setTransactionSuccessful() } finally { db.endTransaction() }; db.execSQL("VACUUM") }
}
