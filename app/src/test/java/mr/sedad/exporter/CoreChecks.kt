package mr.sedad.exporter

import java.io.StringWriter

object CoreChecks {
    fun run():Int {
        var count=0
        fun test(name:String, body:()->Unit) { body(); count++; println("PASS $name") }
        fun eq(actual:Any?,expected:Any?) { check(actual==expected) { "Attendu $expected, obtenu $actual" } }
        val french="""Détails de la transaction
Référence : REF-123
Date et heure : 12/12/2026 09:45
Type : Transfert reçu
Montant : 1 250,50 MRU
Expéditeur : Ahmed Ould Ali
Téléphone de l'expéditeur : +222 22 67 14 17
Bénéficiaire : Mariam
Téléphone du bénéficiaire : 12345678
Commission : 10
TOF : 0
TTE : 2,50
Statut : Réussi"""
        val t=TransactionParser.parse(french)!!
        test("date stricte et originale") { eq(t.date,"2026-12-12"); eq(t.originalDate,"12/12/2026 09:45"); eq(TransactionParser.date("31/02/2026"),""); eq(TransactionParser.date("2026-12-01"),"2026-12-01") }
        test("heure") { eq(t.heure,"09:45"); eq(TransactionParser.time("24:99"),"") }
        test("montants et ambiguïté") { eq(t.montant,"1250.50"); eq(TransactionParser.amount("1.234,56"),"1234.56"); eq(TransactionParser.amount("1,234.56"),"1234.56"); eq(TransactionParser.amount("1 234 567"),"1234567"); eq(TransactionParser.amount("1,234"),""); eq(TransactionParser.amount("1.234.567"),"1234567"); eq(TransactionParser.amount("abc"),"") }
        test("référence") { eq(t.reference,"REF-123") }
        test("téléphones") { eq(t.telephoneExpediteur,"+22222671417"); eq(t.telephoneBeneficiaire,"12345678"); eq(TransactionParser.phone("12"),"") }
        test("noms, statut, frais, devise") { eq(t.expediteur,"Ahmed Ould Ali"); eq(t.beneficiaire,"Mariam"); eq(t.statut,"Réussi"); eq(t.commission,"10"); eq(t.tof,"0"); eq(t.tte,"2.50"); eq(t.devise,"MRU"); check(t.complete) }
        test("arabe et chiffres orientaux") { val a=TransactionParser.parse("تفاصيل العملية\nرقم العملية: ع١٢\nالتاريخ: ١٢/١٢/٢٠٢٦\nالمبلغ: ١٬٢٥٠٫٥٠ MRU\nاسم المرسل: محمد\nهاتف المستفيد: ٢٢٣٣٤٤٥٥\nالحالة: ناجحة")!!; eq(a.reference,"ع12"); eq(a.montant,"1250.50"); eq(a.date,"2026-12-12"); eq(a.expediteur,"محمد"); eq(a.telephoneBeneficiaire,"22334455"); eq(a.statut,"ناجحة") }
        test("valeurs manquantes") { val a=TransactionParser.parse("Référence : R1")!!; eq(a.montant,""); eq(a.devise,""); check(a.needsReview); eq(TransactionParser.parse("Montant : 100"),null) }
        test("libellés séparés et conflits") { val a=TransactionParser.parse("Référence\nR2\nMontant\n100 MRU\nMontant: 200 MRU")!!; eq(a.montant,""); eq(a.confidence["montant"],"CONFLIT") }
        test("filtre écran sensible") { check(TransactionParser.isDetail(french.lines())); check(!TransactionParser.isDetail(listOf("Historique"))); eq(TransactionParser.parse("Référence : R1\nCode PIN : 1234"),null); check(!TransactionParser.isDetail(listOf("تفاصيل العملية","رمز التحقق"))) }
        test("OCR incertain") { val a=TransactionParser.parse(french,"OCR")!!; eq(a.rawOcr,french); eq(a.raw,""); eq(a.confidence["reference"],"INCERTAIN"); check(a.needsReview) }
        test("déduplication référence") { val a=t.copy(beneficiaire=""); check(Dedup.sameReference(a,t)); check(!Dedup.conflict(a,t)); eq(Dedup.merge(a,t).beneficiaire,"Mariam"); check(Dedup.conflict(t,t.copy(montant="5"))) }
        test("déduplication prudente") { check(!Dedup.possible(t,t.copy(reference="R2"))); check(Dedup.possible(t,t.copy(reference=""))); check(!Dedup.possible(t,t.copy(reference="",date="2026-12-11"))) }
        test("CSV BOM, séparateur, guillemets, arabe") { val w=StringWriter(); eq(CsvExporter.write(w,listOf(t.copy(expediteur="محمد; \"Ali\"\nNom"))),1); check(w.toString().startsWith("\uFEFFreference;date;heure;type;montant;devise;expediteur;telephone_expediteur;beneficiaire;telephone_beneficiaire;commission;TOF;TTE;statut;source;confiance\r\n")); check(w.toString().contains("\"محمد; \"\"Ali\"\"\nNom\"")) }
        test("CSV formule neutralisée") { val w=StringWriter(); CsvExporter.write(w,listOf(t.copy(expediteur="=1+1",montant="-10"))); check(w.toString().contains("\"'=1+1\"")); check(w.toString().contains("\"-10\"")) }
        test("100 transactions fictives, parse/export") { val start=System.nanoTime(); val rows=(1..100).map { TransactionParser.parse(french.replace("REF-123","TEST-$it"))!! }; eq(rows.map { it.reference }.toSet().size,100); val w=StringWriter(); eq(CsvExporter.write(w,rows),100); eq(w.toString().split("\r\n").filter { it.isNotEmpty() }.size,101); println("100 transactions fictives : ${(System.nanoTime()-start)/1_000_000} ms JVM") }
        return count+NavigationChecks.run()
    }
    @JvmStatic fun main(args:Array<String>) { println("TOTAL ${run()} PASS") }
}
