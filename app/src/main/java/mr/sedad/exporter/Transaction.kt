package mr.sedad.exporter

import java.util.UUID

data class Transaction(
    val id: String = UUID.randomUUID().toString(),
    val reference: String = "", val date: String = "", val originalDate: String = "",
    val heure: String = "", val type: String = "", val montant: String = "", val devise: String = "",
    val expediteur: String = "", val telephoneExpediteur: String = "",
    val beneficiaire: String = "", val telephoneBeneficiaire: String = "",
    val commission: String = "", val tof: String = "", val tte: String = "", val statut: String = "",
    val source: String = "ACCESSIBILITE", val raw: String = "", val rawOcr: String = "",
    val collectedAt: Long = System.currentTimeMillis(),
    val confidence: Map<String, String> = emptyMap(), val possibleDuplicate: Boolean = false,
    val reviewed: Boolean = false
) {
    fun fields(): Map<String, String> = linkedMapOf(
        "reference" to reference, "date" to date, "heure" to heure, "type" to type,
        "montant" to montant, "devise" to devise, "expediteur" to expediteur,
        "telephone_expediteur" to telephoneExpediteur, "beneficiaire" to beneficiaire,
        "telephone_beneficiaire" to telephoneBeneficiaire, "commission" to commission,
        "TOF" to tof, "TTE" to tte, "statut" to statut)
    val complete: Boolean get() = fields().values.all { it.isNotBlank() }
    val needsReview: Boolean get() = possibleDuplicate || (!reviewed && (!complete || confidence.values.any { it != "ELEVE" && it != "MANUEL" }))
    fun withFields(f: Map<String, String>) = copy(reference=f["reference"].orEmpty(), date=f["date"].orEmpty(),
        heure=f["heure"].orEmpty(), type=f["type"].orEmpty(), montant=f["montant"].orEmpty(), devise=f["devise"].orEmpty(),
        expediteur=f["expediteur"].orEmpty(), telephoneExpediteur=f["telephone_expediteur"].orEmpty(),
        beneficiaire=f["beneficiaire"].orEmpty(), telephoneBeneficiaire=f["telephone_beneficiaire"].orEmpty(),
        commission=f["commission"].orEmpty(), tof=f["TOF"].orEmpty(), tte=f["TTE"].orEmpty(), statut=f["statut"].orEmpty())
}
