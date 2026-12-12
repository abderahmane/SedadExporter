package mr.sedad.exporter

object Dedup {
    private fun same(a:String,b:String) = a.isNotBlank() && b.isNotBlank() && a == b
    fun sameReference(a:Transaction,b:Transaction) = same(a.reference,b.reference)
    fun conflict(a:Transaction,b:Transaction) = a.fields().any { (k,v) -> v.isNotBlank() && b.fields()[k].orEmpty().isNotBlank() && v != b.fields()[k] }
    fun possible(a:Transaction,b:Transaction):Boolean {
        if(a.reference.isNotBlank() && b.reference.isNotBlank()) return sameReference(a,b)
        if (!same(a.date,b.date) || !same(a.montant,b.montant) || !same(a.type,b.type)) return false
        return !conflict(a,b)
    }
    fun merge(a:Transaction,b:Transaction):Transaction {
        require(sameReference(a,b) && !conflict(a,b))
        val fields=a.fields().mapValues { (k,v) -> v.ifBlank { b.fields()[k].orEmpty() } }
        val conf=fields.mapValues { (k,v) -> if(a.fields()[k].orEmpty().isNotBlank()) { val x=a.confidence[k] ?: "INCONNU"; if(x!="MANUEL" && b.fields()[k]==v && b.confidence[k]=="ELEVE") "ELEVE" else x } else if(v.isBlank() && (a.confidence[k]=="CONFLIT" || b.confidence[k]=="CONFLIT")) "CONFLIT" else b.confidence[k] ?: "INCONNU" }
        fun raw(x:String,y:String) = if(y.isBlank() || x==y || x.split("\n---\n").contains(y)) x else listOf(x,y).filter { it.isNotBlank() }.joinToString("\n---\n")
        return a.withFields(fields).copy(originalDate=a.originalDate.ifBlank { b.originalDate }, raw=raw(a.raw,b.raw), rawOcr=raw(a.rawOcr,b.rawOcr),
            source=if(a.source==b.source) a.source else "MIXTE", confidence=conf, reviewed=a.reviewed && fields==a.fields())
    }
}
