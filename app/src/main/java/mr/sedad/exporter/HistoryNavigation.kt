package mr.sedad.exporter

/** Immutable, ephemeral representation of visible accessibility nodes. No Android dependencies. */
data class UiNode(val path: List<Int>, val id: String = "", val kind: String = "", val lines: List<String> = emptyList(),
                  val click: Boolean = false, val scroll: Boolean = false, val forward: Boolean = false,
                  val children: List<UiNode> = emptyList()) {
    fun all(): List<UiNode> = listOf(this) + children.flatMap { it.all() }
    fun texts(): List<String> = lines + children.flatMap { it.texts() }
    fun identity(): NodeIdentity? = if (id.startsWith("mr.digi.sedad:id/") && kind.isNotBlank()) NodeIdentity(id, kind) else null
}
data class NodeIdentity(val id:String,val kind:String)
data class CardHeader(val type:String,val dateTime:String,val amount:String) {
    val key get() = listOf(type,TransactionParser.date(dateTime),TransactionParser.time(dateTime),amount).joinToString("|")
}
data class HistoryCard(val header:CardHeader,val node:UiNode,val action:UiNode?,val expanded:Boolean,val transaction:Transaction?)
data class HistoryPage(val list:UiNode,val cards:List<HistoryCard>,val filter:List<String>) {
    val keys get() = cards.map { it.header.key }
    val unique get() = keys.size == keys.toSet().size
}
object HistoryScanner {
    private val dateTime = Regex("\\d{2}-\\d{2}-\\d{4} \\d{2}:\\d{2}(?::\\d{2})?")
    private val signed = Regex("[+-]\\s*[0-9][0-9 .,'’\\u00a0\\u202f]*\\s+MRU",RegexOption.IGNORE_CASE)
    private val detailLabels = setOf("numero","origine","numero origine","beneficiaire","numero beneficiaire","commission","tof","tte","statut")
    private val requiredTabs = setOf("accueil","historique","transactions qr","ma banque","profil")
    private fun normalized(lines:List<String>) = lines.map(TransactionParser::fold)
    fun isHistory(lines:List<String>):Boolean {
        val f=normalized(lines).toSet()
        return "filtre de date" in f && requiredTabs.all { it in f } && !TransactionParser.isSensitive(lines.joinToString("\n"))
    }
    private fun headerTokens(lines:List<String>):List<String> {
        val out=mutableListOf<String>(); var i=0
        while(i<lines.size) {
            val line=lines[i]; val next=lines.getOrNull(i+1)
            if(next!=null && TransactionParser.fold(next)=="mru" && signed.matches(TransactionParser.digits("$line $next"))) { out.add("$line $next"); i+=2 }
            else { out.add(line); i++ }
        }
        return out
    }
    fun header(original:List<String>):CardHeader? {
        val lines=headerTokens(original)
        // Only the transaction type actually observed in the supplied screen is qualified.
        val ts=lines.filter { TransactionParser.fold(it)=="transfert" }
        val ds=lines.filter { dateTime.matches(TransactionParser.digits(it)) && TransactionParser.date(it).isNotBlank() && TransactionParser.time(it).isNotBlank() }
        val ms=lines.filter { signed.matches(TransactionParser.digits(it)) }
        if(ts.size!=1 || ds.size!=1 || ms.size!=1) return null
        val amount=TransactionParser.amount(ms.single())
        if(amount.isBlank()) return null
        return CardHeader(ts.single(),ds.single(),if(ms.single().trimStart().startsWith("+") && !amount.startsWith("-")) "+${amount.removePrefix("+")}" else amount)
    }
    private fun detailKey(s:String) = detailLabels.any { k -> val f=TransactionParser.fold(s); f==k || f.startsWith("$k:") || f.startsWith("$k ") }
    fun card(n:UiNode):HistoryCard? {
        val lines=n.texts(); val h=header(lines) ?: return null
        val hasDetail=lines.any(::detailKey)
        // A click target must be an isolated header, not a detail/copy/payment control.
        val targets=n.all().filter { it.click && header(it.texts())==h && headerTokens(it.texts()).size==3 && it.children.flatMap { c -> c.all() }.none { c -> c.click || c.scroll } }
        val action=targets.singleOrNull()?.takeIf { hasDetail || headerTokens(lines).size==3 }
        val detail=if(hasDetail) {
            val headerLines=headerTokens(lines).filterNot { it==h.type || it==h.dateTime || signed.matches(TransactionParser.digits(it)) }
            val raw=lines.joinToString("\n")
            val parsed=TransactionParser.parse("Type : ${h.type}\nDate : ${h.dateTime}\nMontant : ${h.amount} MRU\n"+headerLines.joinToString("\n"))
            parsed?.takeIf { it.montant==h.amount }?.copy(raw=raw)?.takeIf { it.reference.isNotBlank() && it.date==TransactionParser.date(h.dateTime) && it.heure==TransactionParser.time(h.dateTime) && it.devise=="MRU" }
        } else null
        return HistoryCard(h,n,action,hasDetail,detail)
    }
    fun scan(root:UiNode):HistoryPage? {
        val lines=root.texts(); if(!isHistory(lines)) return null
        val filter=lines.filter { TransactionParser.fold(it).startsWith("du |") || TransactionParser.fold(it).startsWith("au |") }
        if(filter.size!=2 || filter.any { TransactionParser.date(it).isBlank() }) return null
        val candidates=root.all().filter { it.scroll }.mapNotNull { list ->
            if(list.children.isEmpty()) return@mapNotNull null
            val cards=list.children.map { card(it) ?: return@mapNotNull null }
            // No additional card headers elsewhere in the window.
            if(lines.count { TransactionParser.fold(it)=="transfert" }!=cards.size) return@mapNotNull null
            HistoryPage(list,cards,filter)
        }
        return candidates.singleOrNull()
    }
}
data class NavigationProfile(val list:NodeIdentity,val header:NodeIdentity)
/** Qualification is a local, manual closed -> opened -> closed -> scrolled demonstration. */
class NavigationQualification {
    private var first:HistoryPage?=null
    private var opened:String?=null
    private var closed=false
    private var profile:NavigationProfile?=null
    fun observe(page:HistoryPage):NavigationProfile? {
        val list=page.list.identity() ?: return null
        if(!page.unique || page.cards.any { it.action?.identity()==null }) return null
        val ids=page.cards.mapNotNull { it.action?.identity() }.distinct()
        if(ids.size!=1) return null
        val p=NavigationProfile(list,ids.single())
        if(profile!=null && p!=profile) { first=null; opened=null; closed=false; profile=null; return null }
        if(first==null) { if(page.list.forward && page.cards.none { it.expanded }) { first=page; profile=p }; return null }
        val initial=first!!
        if(page.filter!=initial.filter) { first=null; opened=null; closed=false; profile=null; return null }
        if(opened==null) {
            val c=page.cards.singleOrNull { it.expanded } ?: return null
            if(c.header.key in initial.keys && c.transaction?.complete==true) opened=c.header.key
            return null
        }
        if(!closed) { if(page.cards.none { it.expanded } && page.keys==initial.keys) closed=true; return null }
        if(page.cards.none { it.expanded } && overlap(initial.keys,page.keys)>0 && page.keys!=initial.keys) return p
        return null
    }
    fun instruction() = when { first==null -> "Qualification : affichez des cartes fermées avec identifiants accessibles"; opened==null -> "Qualification : ouvrez manuellement une carte complète"; !closed -> "Qualification : refermez la même carte"; else -> "Qualification : défilez légèrement vers le bas (avec recouvrement)" }
}
/** Returns a unique suffix/prefix overlap; repeated or ambiguous headers are never skipped. */
fun overlap(old:List<String>,next:List<String>):Int {
    val matches=(1..minOf(old.size,next.size)).filter { old.takeLast(it)==next.take(it) }
    return matches.singleOrNull() ?: 0
}
sealed interface NavDecision {
    data class Click(val path:List<Int>,val key:String,val opening:Boolean):NavDecision
    data class Save(val transaction:Transaction):NavDecision
    data class Scroll(val path:List<Int>):NavDecision
    data class Stop(val reason:String):NavDecision
    data object Wait:NavDecision
}
/** Deterministic controller. Actions require observed transitions and explicit save acknowledgement. */
class HistoryNavigator(private val profile:NavigationProfile) {
    private var filter:List<String>?=null
    private var viewport:List<String>?=null
    private var index=0
    private val seen=mutableSetOf<String>()
    private val refs=mutableSetOf<String>()
    private var phase="READY"
    private var key=""
    private var started=0L
    private var pendingReference=""
    fun saved(reference:String) { check(phase=="SAVE" && reference==pendingReference); refs.add(reference); phase="CLOSE" }
    fun next(page:HistoryPage,now:Long):NavDecision {
        fun stop(reason:String)=NavDecision.Stop(reason)
        if(page.list.identity()!=profile.list || page.cards.any { it.action?.identity()!=profile.header } || !page.unique) return stop("Structure ambiguë ou non qualifiée")
        if(filter==null) filter=page.filter
        if(filter!=page.filter) return stop("Filtre de dates modifié")
        if(phase in setOf("OPENING","CLOSING","SCROLLING") && now-started>5000) return stop("Transition non confirmée : reprise manuelle")
        val expanded=page.cards.filter { it.expanded }
        if(expanded.size>1) return stop("Plusieurs cartes ouvertes")
        if(phase=="OPENING") {
            val c=expanded.singleOrNull() ?: return NavDecision.Wait
            if(c.header.key!=key) return stop("Mauvaise carte ouverte")
            val t=c.transaction?.takeIf { it.complete } ?: return NavDecision.Wait
            if(t.reference in refs) return stop("Référence déjà vue à une autre position")
            pendingReference=t.reference; phase="SAVE"; return NavDecision.Save(t)
        }
        if(phase=="SAVE") return stop("Enregistrement non confirmé")
        if(phase=="CLOSE") {
            val c=expanded.singleOrNull()?.takeIf { it.header.key==key && it.transaction?.reference==pendingReference } ?: return stop("Carte enregistrée modifiée")
            phase="CLOSING"; started=now; return NavDecision.Click(c.action!!.path,key,false)
        }
        if(phase=="CLOSING") {
            if(expanded.isNotEmpty()) return NavDecision.Wait
            if(page.keys!=viewport) return stop("Position modifiée après fermeture")
            seen.add(key); index++; phase="READY"
        }
        if(phase=="SCROLLING") {
            if(expanded.isNotEmpty()) return stop("Carte ouverte pendant le défilement")
            val old=viewport!!
            if(page.keys==old) return NavDecision.Wait
            val shared=overlap(old,page.keys)
            if(shared==0 || shared==page.keys.size || page.keys.drop(shared).any { it in seen }) return stop("Recouvrement de pages insuffisant ou ambigu")
            viewport=page.keys; index=shared; phase="READY"
        }
        if(expanded.isNotEmpty()) return stop("Fermez les cartes avant de démarrer")
        if(viewport==null) viewport=page.keys
        if(page.keys!=viewport) return stop("Historique déplacé manuellement")
        if(index>=page.cards.size) {
            if(!page.list.forward) return stop("Fin visible : exhaustivité à vérifier")
            phase="SCROLLING"; started=now; return NavDecision.Scroll(page.list.path)
        }
        val c=page.cards[index]; if(c.header.key in seen) return stop("Carte potentiellement répétée")
        key=c.header.key; phase="OPENING"; started=now
        return NavDecision.Click(c.action!!.path,key,true)
    }
}
