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
    private val refresh=object:Runnable { override fun run() { update(); handler.postDelayed(this,1000) } }
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(24,24,24,24) }
    private fun scroll(view:LinearLayout)=ScrollView(this).apply { addView(view) }
    private fun text(parent:LinearLayout,s:String,size:Float=16f):TextView=TextView(this).apply { text=s; textSize=size; setPadding(0,8,0,8); parent.addView(this) }
    private fun button(parent:LinearLayout,s:String,action:()->Unit)=Button(this).apply { text=s; setAllCaps(false); setOnClickListener { try { action() } catch(_:Exception) { toast("Action impossible. Vérifiez les autorisations et l’espace disponible.") } }; parent.addView(this) }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        body=column(); val mainScroll=scroll(body); setContentView(mainScroll); androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mainScroll) { v, insets -> val b=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()); v.setPadding(b.left,b.top,b.right,b.bottom); insets }; text(body,"Sedad Exporter 0.3",24f)
        if(getSharedPreferences("sedad_exporter",MODE_PRIVATE).contains("captured_rows")) text(body,"Anciennes captures brutes 0.1 présentes : non importées, car non vérifiées. Effacer les données les supprimera également.",13f)
        text(body,"Collecte locale en lecture seule. Connectez-vous vous-même à Sedad et ouvrez l’historique. Le mode automatique exige une qualification locale des cartes et du défilement. Aucune opération bancaire.")
        status=text(body,"")
        button(body,"Activer le service") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button(body,"Ouvrir Sedad") { openSedad() }
        ocr=CheckBox(this).apply { text="Autoriser l’OCR manuel (Android 14+, français)"; body.addView(this) }
        text(body,"OCR : utilisez le bouton d’accessibilité Android sur un détail reconnu. Si l’écran est protégé ou non reconnu, la capture est refusée.",13f)
        button(body,"Démarrer l’extraction manuelle") { startCapture() }
        button(body,"Qualifier la navigation (sans clic automatique)") { AlertDialog.Builder(this).setTitle("Qualification locale") .setMessage("Dans Sedad, sélectionnez vos dates et fermez les cartes. Ouvrez une carte Transfert complète, attendez deux secondes, refermez-la, puis défilez légèrement vers le bas en gardant des cartes communes. Revenez ensuite dans Exporter pour vérifier le résultat. Aucun clic simulé pendant cette qualification.").setNegativeButton("Annuler",null).setPositiveButton("Commencer") { _,_->startCapture(CaptureSession.Mode.QUALIFY) }.show() }
        button(body,"Démarrer l’extraction automatique") { if(SedadAccessibilityService.navigationProfile==null) toast("Qualification locale obligatoire") else AlertDialog.Builder(this).setTitle("Navigation en lecture seule").setMessage("Placez l’historique au début de la période et fermez toutes les cartes. Les seules actions autorisées sont l’ouverture, la fermeture des cartes et le défilement de la liste qualifiée. En cas de doute, arrêt immédiat.").setNegativeButton("Annuler",null).setPositiveButton("Démarrer") { _,_->startCapture(CaptureSession.Mode.AUTO) }.show() }
        button(body,"Mettre en pause") { CaptureSession.pause(); update() }
        button(body,"Reprendre") { if(CaptureSession.mode==CaptureSession.Mode.AUTO) toast("Pour reprendre en automatique, fermez les cartes et utilisez Démarrer l’extraction automatique. Les données restent enregistrées.") else startCapture() }
        button(body,"Exporter CSV") { CaptureSession.pause(); startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="text/csv"; putExtra(Intent.EXTRA_TITLE,"sedad-transactions.csv") },100) }
        button(body,"Partager CSV") { CaptureSession.pause(); share() }
        button(body,"Consulter les transactions") { CaptureSession.pause(); browse() }
        button(body,"Effacer les données") { CaptureSession.stop(); AlertDialog.Builder(this).setTitle("Effacer toutes les données locales ?").setMessage("Les transactions et fichiers de partage locaux seront supprimés. Les CSV déjà exportés ailleurs ne sont pas supprimés.").setNegativeButton("Annuler",null).setPositiveButton("Effacer") { _,_-> try { store.clearAll(); check(File(cacheDir,"exports").deleteRecursively()); getSharedPreferences("sedad_exporter",MODE_PRIVATE).edit().clear().commit().also { check(it) }; update(); toast("Données locales effacées") } catch(_:Exception) { toast("Échec de suppression") } }.show() }
        update()
    }
    override fun onResume() { super.onResume(); if(CaptureSession.active()) CaptureSession.pause("Retour à Sedad Exporter"); handler.removeCallbacks(refresh); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    private fun update() { try { val rows=store.all(); status.text="Service : ${if(SedadAccessibilityService.connected) "actif" else "inactif"}\nQualification : ${if(SedadAccessibilityService.navigationProfile!=null) "acquise (session locale)" else "non acquise"}\nMode : ${CaptureSession.mode}\nExtraction : ${CaptureSession.state}\n${CaptureSession.status}\nTransactions : ${rows.size}\nDétails complets : ${rows.count { it.complete }}\nDoublons ignorés : ${store.duplicates()}\nÀ vérifier : ${rows.count { it.needsReview }}\nDernière collecte : ${rows.maxOfOrNull { it.collectedAt }?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "—"}" } catch(_:Exception) { status.text="Stockage indisponible" } }
    private fun openSedad():Boolean { val intent=packageManager.getLaunchIntentForPackage(CaptureSession.TARGET); if(intent==null) { toast("Sedad n’est pas installé ou accessible"); return false }; startActivity(intent); return true }
    private fun startCapture(mode:CaptureSession.Mode=CaptureSession.Mode.MANUAL) { if(!SedadAccessibilityService.connected) { toast("Activez le service d’accessibilité"); return }; CaptureSession.arm(ocr.isChecked && mode==CaptureSession.Mode.MANUAL,mode); if(!openSedad()) CaptureSession.stop(); update() }
    @Deprecated("Activity result API retained for existing platform Activity")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) { super.onActivityResult(requestCode,resultCode,data); if(requestCode!=100 || resultCode!=RESULT_OK) return; val uri=data?.data ?: return; try { val rows=store.all(); val output=contentResolver.openOutputStream(uri,"wt") ?: error("Sortie indisponible"); val count=OutputStreamWriter(output,Charsets.UTF_8).use { CsvExporter.write(it,rows) }; toast("$count lignes exportées") } catch(_:Exception) { toast("Export échoué : le fichier peut être incomplet") } }
    private fun share() { val dir=File(cacheDir,"exports"); dir.deleteRecursively(); check(dir.mkdirs()); val file=File(dir,"sedad-transactions.csv"); val count=file.writer(Charsets.UTF_8).use { CsvExporter.write(it,store.all()) }; val uri=FileProvider.getUriForFile(this,"$packageName.files",file); startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type="text/csv"; putExtra(Intent.EXTRA_STREAM,uri); clipData=android.content.ClipData.newRawUri("CSV",uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) },"Partager $count transactions")) }
    private fun browse() { val rows=store.all(); if(rows.isEmpty()) { toast("Aucune transaction"); return }; val labels=rows.map { "${it.reference.ifBlank { "Sans référence" }} • ${it.date} • ${it.montant} ${it.devise}${if(it.needsReview) " • À vérifier" else ""}" }; AlertDialog.Builder(this).setTitle("${rows.size} transactions").setItems(labels.toTypedArray()) { _,i -> edit(rows[i]) }.setNegativeButton("Fermer",null).show() }
    private fun edit(t:Transaction) {
        val panel=column(); text(panel,"Source : ${t.source} • ${if(t.possibleDuplicate) "Doublon possible" else ""}")
        val edits=t.fields().mapValues { (k,v)-> text(panel,"$k (${t.confidence[k] ?: "INCONNU"})",13f); EditText(this).apply { setText(v); setSingleLine(true); panel.addView(this) } }
        text(panel,"Date originale : ${t.originalDate}\nTexte brut :\n${t.raw}\nOCR :\n${t.rawOcr}",13f)
        val distinct=CheckBox(this).apply { text="J’ai vérifié : cette transaction est distincte"; panel.addView(this) }
        val dialog=AlertDialog.Builder(this).setTitle("Vérifier / corriger").setView(scroll(panel)).setNegativeButton("Annuler",null).setNeutralButton("Supprimer",null).setPositiveButton("Enregistrer",null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { try { val fields=edits.mapValues { it.value.text.toString().trim() }; if(fields.values.any(TransactionParser::isSensitive)) { toast("Valeur sensible refusée"); return@setOnClickListener }; store.save(t.withFields(fields).copy(reviewed=true,confidence=fields.mapValues { if(it.value.isBlank()) "INCONNU" else "MANUEL" }),distinct.isChecked); dialog.dismiss(); update() } catch(_:Exception) { toast("Correction non enregistrée") } }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { AlertDialog.Builder(this).setMessage("Supprimer cette transaction ?").setNegativeButton("Annuler",null).setPositiveButton("Supprimer") { _,_->store.delete(t.id); dialog.dismiss(); update() }.show() }
        }; dialog.show()
    }
}
