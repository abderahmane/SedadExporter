package mr.sedad.exporter

import java.io.Writer

object CsvExporter {
    val columns = Transaction().fields().keys.toList()+listOf("source","confiance")
    private val numeric = setOf("montant","commission","TOF","TTE")
    private fun escape(s:String,key:String):String {
        val dangerous = s.trimStart().firstOrNull() in listOf('=','+','-','@','\t','\r') || s.firstOrNull() in listOf('\t','\r','\n')
        val value = if(dangerous && !(key in numeric && s.matches(Regex("[+-]?\\d+(?:\\.\\d+)?")))) "'"+s else s
        return "\""+value.replace("\"","\"\"")+"\""
    }
    fun write(writer:Writer, rows:List<Transaction>):Int {
        writer.write("\uFEFF"+columns.joinToString(";")+"\r\n")
        for(t in rows) {
            val values=t.fields()+mapOf("source" to t.source,"confiance" to (t.confidence.entries.joinToString(",") { "${it.key}:${it.value}" }+if(t.possibleDuplicate) ",DOUBLON_POSSIBLE" else ""))
            writer.write(columns.joinToString(";") { escape(values[it].orEmpty(),it) }+"\r\n")
        }
        writer.flush(); return rows.size
    }
}
