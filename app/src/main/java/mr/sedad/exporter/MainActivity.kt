package mr.sedad.exporter

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStreamWriter
import java.text.DateFormat
import java.util.Date

class MainActivity : Activity() {
    private val store by lazy { TransactionStore.get(this) }
    private val handler=Handler(Looper.getMainLooper())
    private lateinit var status:TextView
    private lateinit var ocr:CheckBox
    private lateinit var body:LinearLayout
    private var storageFailure:StorageDiagnostics.Failure?=null
    private val refresh=object:Runnable { override fun run() { update(); handler.postDelayed(this,1000) } }
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(24,24,24,24) }
    private fun scroll(view:LinearLayout)=ScrollView(this).apply { addView(view) }
    private fun text(parent:LinearLayout,s:String,size:Float=16f):TextView=TextView(this).apply { text=s; textSize=size; setPadding(0,8,0,8); parent.addView(this) }
    private fun button(parent:LinearLayout,s:String,action:()->Unit)=Button(this).apply {
        text=s; setAllCaps(false); setOnClickListener { guarded(s,action) }; parent.addView(this)
    }
    private fun guarded(actionName:String, action:()->Unit) {
        try { action() } catch(e:Exception) { showError(actionName,e) }
    }
    private fun showError(actionName:String, error:Exception) {
        AlertDialog.Builder(this).setTitle(actionName)
            .setMessage(StorageDiagnostics.describe(error).display()+"\n\nAucun détail de transaction n’est inclus dans ce diagnostic.")
            .setPositiveButton("Fermer",null).show()
    }
    private fun diagnoseStorage() {
        val result=try { store.verifyStorage() } catch(e:Exception) {
            storageFailure=StorageDiagnostics.describe(e); update(); throw e
        }
        storageFailure=null
        AlertDialog.Builder(this).setTitle("Diagnostic du stockage")
            .setMessage("Stockage : opérationnel\nBase privée SQLite ouverte en écriture ; lecture et intégrité contrôlées.\nTransactions : ${result.rows.size}\nDoublons ignorés : ${result.duplicates}\nAucune transaction ajoutée ou effacée par ce test.")
            .setPositiveButton("Fermer",null).show()
        update()
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        body=column(); val mainScroll=scroll(body); setContentView(mainScroll); androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mainScroll) { v, insets -> val b=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()); v.setPadding(b.left,b.top,b.right,b.bottom); insets }; text(body,"Sedad Exporter ${packageManager.getPackageInfo(packageName,0).versionName}",24f)
        if(getSharedPreferences("sedad_exporter",MODE_PRIVATE).contains("captured_rows")) text(body,"Anciennes captures brutes 0.1 présentes : non importées, car non vérifiées. Effacer les données les supprimera également.",13f)
        text(body,"Collecte locale en lecture seule. Connectez-vous vous-même à Sedad et ouvrez l’historique. Le mode automatique exige une qualification locale des cartes et du défilement. Aucune opération bancaire.")
        status=text(body,"")
        button(body,"Diagnostic du stockage") { diagnoseStorage() }
        button(body,"Activer le service") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button(body,"Ouvrir Sedad") { openSedad() }
        ocr=CheckBox(this).apply { text="Autoriser l’OCR manuel (Android 14+, français)"; body.addView(this) }
        text(body,"OCR : utilisez le bouton d’accessibilité Android sur un détail reconnu. Si l’écran est protégé ou non reconnu, la capture est refusée.",13f)
        button(body,"Démarrer l’extraction manuelle") { startCapture() }
        button(body,"Qualifier la navigation (sans clic automatique)") { AlertDialog.Builder(this).setTitle("Qualification locale") .setMessage("Dans Sedad, sélectionnez vos dates et fermez les cartes. Ouvrez une carte Transfert complète, attendez deux secondes, refermez-la, puis défilez légèrement vers le bas en gardant des cartes communes. Revenez ensuite dans Exporter pour vérifier le résultat. Aucun clic simulé pendant cette qualification.").setNegativeButton("Annuler",null).setPositiveButton("Commencer") { _,_->guarded("Démarrer la qualification") { startCapture(CaptureSession.Mode.QUALIFY) } }.show() }
        button(body,"Démarrer l’extraction automatique") { if(SedadAccessibilityService.navigationProfile==null) toast("Qualification locale obligatoire") else AlertDialog.Builder(this).setTitle("Navigation en lecture seule").setMessage("Placez l’historique au début de la période et fermez toutes les cartes. Les seules actions autorisées sont l’ouverture, la fermeture des cartes et le défilement de la liste qualifiée. En cas de doute, arrêt immédiat.").setNegativeButton("Annuler",null).setPositiveButton("Démarrer") { _,_->guarded("Démarrer l’extraction automatique") { startCapture(CaptureSession.Mode.AUTO) } }.show() }
        button(body,"Mettre en pause") { CaptureSession.pause(); update() }
        button(body,"Reprendre") { if(CaptureSession.mode==CaptureSession.Mode.AUTO) toast("Pour reprendre en automatique, fermez les cartes et utilisez Démarrer l’extraction automatique. Les données restent enregistrées.") else startCapture() }
        button(body,"Exporter CSV") { CaptureSession.pause(); store.all(); startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="text/csv"; putExtra(Intent.EXTRA_TITLE,"sedad-transactions.csv") },100) }
        button(body,"Partager CSV") { CaptureSession.pause(); share() }
        button(body,"Consulter les transactions") { CaptureSession.pause(); browse() }
        button(body,"Effacer les données") { CaptureSession.stop(); AlertDialog.Builder(this).setTitle("Effacer toutes les données locales ?").setMessage("Les transactions et fichiers de partage locaux seront supprimés. Les CSV déjà exportés ailleurs ne sont pas supprimés.").setNegativeButton("Annuler",null).setPositiveButton("Effacer") { _,_-> guarded("Suppression locale (peut être partielle)") { store.clearAll(); check(File(cacheDir,"exports").deleteRecursively()); getSharedPreferences("sedad_exporter",MODE_PRIVATE).edit().clear().commit().also { check(it) }; update(); toast("Données locales effacées") } }.show() }
        update()
    }
    override fun onResume() { super.onResume(); storageFailure=null; if(CaptureSession.active()) CaptureSession.pause("Retour à Sedad Exporter"); handler.removeCallbacks(refresh); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    private fun setStatus(message:String) { if(status.text.toString()!=message) status.text=message }
    private fun update() {
        val info="Service : ${if(SedadAccessibilityService.connected) "actif" else "inactif"}\nQualification : ${if(SedadAccessibilityService.navigationProfile!=null) "acquise (session locale)" else "non acquise"}"
        fun unavailable(failure:StorageDiagnostics.Failure) {
            setStatus("$info\nExtraction : ${CaptureSession.state}\nStockage indisponible : ${failure.display()}\nUtilisez Diagnostic du stockage. Les compteurs ne sont pas disponibles.")
        }
        storageFailure?.let { unavailable(it); return }
        try {
            val snapshot=store.snapshot(); val rows=snapshot.rows
            setStatus("$info\nMode : ${CaptureSession.mode}\nExtraction : ${CaptureSession.state}\n${CaptureSession.status}\nStockage : opérationnel\nTransactions : ${rows.size}\nDétails complets : ${rows.count { it.complete }}\nDoublons ignorés : ${snapshot.duplicates}\nÀ vérifier : ${rows.count { it.needsReview }}\nDernière collecte : ${rows.maxOfOrNull { it.collectedAt }?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "—"}")
        } catch(e:Exception) {
            if(CaptureSession.active() || CaptureSession.state==CaptureSession.State.ARMED) CaptureSession.pause(StorageDiagnostics.captureMessage(e))
            val failure=StorageDiagnostics.describe(e)
            storageFailure=failure // Do not retry a failing database every second.
            unavailable(failure)
        }
    }
    private fun openSedad():Boolean { val intent=packageManager.getLaunchIntentForPackage(CaptureSession.TARGET); if(intent==null) { toast("Sedad n’est pas installé ou accessible"); return false }; startActivity(intent); return true }
    private fun startCapture(mode:CaptureSession.Mode=CaptureSession.Mode.MANUAL) { if(!SedadAccessibilityService.connected) { toast("Activez le service d’accessibilité"); return }; store.snapshot(); storageFailure=null; CaptureSession.arm(ocr.isChecked && mode==CaptureSession.Mode.MANUAL,mode); try { if(!openSedad()) CaptureSession.stop() } catch(e:Exception) { CaptureSession.stop(); throw e }; update() }
    @Deprecated("Activity result API retained for existing platform Activity")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) { super.onActivityResult(requestCode,resultCode,data); if(requestCode!=100 || resultCode!=RESULT_OK) return; val uri=data?.data ?: return; try { val rows=store.all(); val output=contentResolver.openOutputStream(uri,"wt") ?: error("Sortie indisponible"); val count=OutputStreamWriter(output,Charsets.UTF_8).use { CsvExporter.write(it,rows) }; toast("$count lignes exportées") } catch(e:Exception) { showError("Export échoué (fichier potentiellement incomplet)",e) } }
    private fun share() { val rows=store.all(); val dir=File(cacheDir,"exports"); check(dir.deleteRecursively()); check(dir.mkdirs() || dir.isDirectory); val file=File(dir,"sedad-transactions.csv"); val count=file.writer(Charsets.UTF_8).use { CsvExporter.write(it,rows) }; val uri=FileProvider.getUriForFile(this,"$packageName.files",file); startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type="text/csv"; putExtra(Intent.EXTRA_STREAM,uri); clipData=android.content.ClipData.newRawUri("CSV",uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) },"Partager $count transactions")) }
    private fun browse() { val rows=store.all(); if(rows.isEmpty()) { AlertDialog.Builder(this).setTitle("Consulter les transactions").setMessage("Aucune transaction enregistrée.").setPositiveButton("Fermer",null).show(); return }; val labels=rows.map { "${it.reference.ifBlank { "Sans référence" }} • ${it.date} • ${it.montant} ${it.devise}${if(it.needsReview) " • À vérifier" else ""}" }; AlertDialog.Builder(this).setTitle("${rows.size} transactions").setItems(labels.toTypedArray()) { _,i -> guarded("Ouvrir la transaction") { edit(rows[i]) } }.setNegativeButton("Fermer",null).show() }
    private fun edit(t:Transaction) {
        val panel=column(); text(panel,"Source : ${t.source} • ${if(t.possibleDuplicate) "Doublon possible" else ""}")
        val edits=t.fields().mapValues { (k,v)-> text(panel,"$k (${t.confidence[k] ?: "INCONNU"})",13f); EditText(this).apply { setText(v); setSingleLine(true); panel.addView(this) } }
        text(panel,"Date originale : ${t.originalDate}\nTexte brut :\n${t.raw}\nOCR :\n${t.rawOcr}",13f)
        val distinct=CheckBox(this).apply { text="J’ai vérifié : cette transaction est distincte"; panel.addView(this) }
        val dialog=AlertDialog.Builder(this).setTitle("Vérifier / corriger").setView(scroll(panel)).setNegativeButton("Annuler",null).setNeutralButton("Supprimer",null).setPositiveButton("Enregistrer",null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { try { val fields=edits.mapValues { it.value.text.toString().trim() }; if(fields.values.any(TransactionParser::isSensitive)) { toast("Valeur sensible refusée"); return@setOnClickListener }; store.save(t.withFields(fields).copy(reviewed=true,confidence=fields.mapValues { if(it.value.isBlank()) "INCONNU" else "MANUEL" }),distinct.isChecked); dialog.dismiss(); update() } catch(e:Exception) { showError("Correction non enregistrée",e) } }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { AlertDialog.Builder(this).setMessage("Supprimer cette transaction ?").setNegativeButton("Annuler",null).setPositiveButton("Supprimer") { _,_->guarded("Supprimer la transaction") { store.delete(t.id); dialog.dismiss(); update() } }.show() }
        }; dialog.show()
    }
}
