package mr.sedad.exporter

object NavigationChecks {
    private val listId="mr.digi.sedad:id/history_list_fixture"
    private val headerId="mr.digi.sedad:id/card_header_fixture"
    private val profile=NavigationProfile(NodeIdentity(listId,"List"),NodeIdentity(headerId,"Header"))
    private val filters=listOf("Du | 11-12-2026","Au | 12-12-2026")
    private val chrome=listOf("Filtre de date")+filters+listOf("Accueil","Historique","Transactions QR","Ma banque","Profil")
    private fun root(numbers:List<Int>,open:Int?=null,forward:Boolean=true,duplicate:Boolean=false,unknown:Boolean=false,headerResource:String=headerId,split:Boolean=false,filter:List<String> = filters):UiNode {
        val cards=numbers.mapIndexed { i,n ->
            val number=if(duplicate) numbers.first() else n
            val amount=if(number==1) "+ 1.000,00" else if(number==2) "- 900,00" else "+ $number,00"
            val path=listOf(0,i)
            val header=UiNode(path+0,headerResource,"Header",listOf("Transfert","12-12-2026 07:20")+(if(split) listOf(amount,"MRU") else listOf("$amount MRU")),click=true)
            val details=if(n==open) listOf(UiNode(path+1,lines=listOf("Numéro","FIXTURE-$n","Origine","Ahmed Fictif","Numéro origine","22000001","Bénéficiaire","Destinataire fictif","Numéro bénéficiaire","22000002","Commission","0,00","TOF","0,00","TTE","0,00","Statut","CONFIRMÉ"))) else emptyList()
            UiNode(path,children=listOf(header)+details)
        } + if(unknown) listOf(UiNode(listOf(0,numbers.size),lines=listOf("Type inconnu"))) else emptyList()
        return UiNode(emptyList(),lines=chrome.filterNot { it in filters }+filter,children=listOf(UiNode(listOf(0),listId,"List",scroll=true,forward=forward,children=cards)))
    }
    private fun page(vararg n:Int,open:Int?=null,forward:Boolean=true)=HistoryScanner.scan(root(n.toList(),open,forward))!!
    fun run():Int {
        var count=0
        fun test(name:String, f:()->Unit) { f(); count++; println("PASS navigation $name") }
        test("capture de référence, données fictives") { val t=page(2,1,open=1).cards[1].transaction!!; check(t.complete); check(t.reference=="FIXTURE-1" && t.expediteur=="Ahmed Fictif" && t.telephoneExpediteur=="22000001" && t.date=="2026-12-12" && t.heure=="07:20" && t.montant=="+1000.00" && t.statut=="CONFIRMÉ"); check(page(2,open=2).cards[0].transaction!!.montant=="-900.00") }
        test("montant et devise séparés") { check(HistoryScanner.scan(root(listOf(1),1,split=true))!!.cards.single().transaction!!.complete) }
        test("isolation de deux cartes ouvertes") { val p=page(1,2,open=2); check(p.cards[0].transaction==null); check(p.cards[1].transaction!!.reference=="FIXTURE-2") }
        test("rejet écran sensible") { check(HistoryScanner.scan(root(listOf(1)).let { it.copy(lines=it.lines+"Code PIN") })==null) }
        test("rejet carte inconnue") { check(HistoryScanner.scan(root(listOf(1),unknown=true))==null) }
        test("qualification exige démonstration complète") { val q=NavigationQualification(); check(q.observe(page(1,2))==null); check(q.observe(page(1,2,open=1))==null); check(q.observe(page(1,2))==null); check(q.observe(page(2,3))==profile) }
        test("qualification sans ID impossible") { val q=NavigationQualification(); check(q.observe(HistoryScanner.scan(root(listOf(1,2),headerResource=""))!!)==null); check(q.observe(page(1,2,open=1))==null); check(q.observe(page(1,2))==null) }
        test("clic, attente, sauvegarde, fermeture, défilement") { val nav=HistoryNavigator(profile); check(nav.next(page(1),0) is NavDecision.Click); check(nav.next(page(1),1)==NavDecision.Wait); val t=(nav.next(page(1,open=1),2) as NavDecision.Save).transaction; nav.saved(t.reference); check((nav.next(page(1,open=1),3) as NavDecision.Click).opening.not()); check(nav.next(page(1),4) is NavDecision.Scroll) }
        test("pas de fermeture sans écriture confirmée") { val nav=HistoryNavigator(profile); nav.next(page(1),0); nav.next(page(1,open=1),1); check(nav.next(page(1,open=1),2) is NavDecision.Stop) }
        test("mauvaise carte ouverte") { val nav=HistoryNavigator(profile); nav.next(page(1,2),0); check(nav.next(page(1,2,open=2),1) is NavDecision.Stop) }
        test("changement filtre") { val nav=HistoryNavigator(profile); nav.next(page(1),0); check(nav.next(HistoryScanner.scan(root(listOf(1),filter=listOf("Du | 01-12-2026","Au | 12-12-2026")))!!,1) is NavDecision.Stop) }
        test("doublons d’en-tête non fusionnés") { val nav=HistoryNavigator(profile); check(nav.next(HistoryScanner.scan(root(listOf(1,2),duplicate=true))!!,0) is NavDecision.Stop) }
        test("délai d’ouverture") { val nav=HistoryNavigator(profile); nav.next(page(1),0); check(nav.next(page(1),5001) is NavDecision.Stop) }
        test("défilement sans recouvrement refusé") { val nav=HistoryNavigator(profile); nav.next(page(1),0); val t=(nav.next(page(1,open=1),1) as NavDecision.Save).transaction; nav.saved(t.reference); nav.next(page(1,open=1),2); nav.next(page(1),3); check(nav.next(page(2),4) is NavDecision.Stop) }
        test("ID d’action changé") { val nav=HistoryNavigator(profile); check(nav.next(HistoryScanner.scan(root(listOf(1),headerResource="mr.digi.sedad:id/other"))!!,0) is NavDecision.Stop) }
        test("100 transactions fictives en pages avec recouvrement") {
            val nav=HistoryNavigator(profile); var clock=0L; val refs=mutableListOf<String>(); var first=1
            while(first<=100) {
                val last=minOf(first+4,100); val nums=(first..last).toList(); val forward=last<100
                fun p(open:Int?=null)=HistoryScanner.scan(root(nums,open,forward))!!
                val start=if(first==1) first else first+1
                for(n in start..last) {
                    val a=nav.next(p(),clock++) as NavDecision.Click; check(a.opening)
                    val t=(nav.next(p(n),clock++) as NavDecision.Save).transaction; refs.add(t.reference); nav.saved(t.reference)
                    check(!(nav.next(p(n),clock++) as NavDecision.Click).opening)
                }
                val d=nav.next(p(),clock++)
                if(!forward) { check(d is NavDecision.Stop); break }
                check(d is NavDecision.Scroll); first=last
            }
            check(refs.size==100 && refs.toSet().size==100)
        }
        return count
    }
}
