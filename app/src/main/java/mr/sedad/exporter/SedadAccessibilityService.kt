package mr.sedad.exporter

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityButtonController
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Read-only history navigation; only qualified header clicks and list scrolling are allowed. */
class SedadAccessibilityService : AccessibilityService() {
    companion object {
        var connected=false; private set
        var navigationProfile:NavigationProfile?=null; private set
    }
    private var qualification=NavigationQualification()
    private var navigator:HistoryNavigator?=null
    private val savedRaw=mutableMapOf<String,String>()
    private var lastActionAt=0L
    private fun targetVersion()=runCatching { packageManager.getPackageInfo(CaptureSession.TARGET,0).versionName }.getOrNull()
    private val handler=Handler(Looper.getMainLooper())
    private val store by lazy { TransactionStore.get(this) }
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private var recognizerUsed=false
    private var lastRaw=""; private var visitId:String?=null; private var previousGeneration=-1L
    private var lastOcr=""; private var seenTarget=false; private var busy=false; private var screenEpoch=0L; private var screenSignature=""; private var armedAt=0L
    private data class Screen(val window:Int,val lines:List<String>,val safe:Boolean,val page:HistoryPage?,val history:Boolean)
    private val tick=object:Runnable { override fun run() { try { inspect() } catch(e:Exception) { CaptureSession.pause(StorageDiagnostics.captureMessage(e)) }; handler.postDelayed(this,200) } }
    private val buttonCallback=object:AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller:AccessibilityButtonController) { requestOcr() }
    }
    override fun onServiceConnected() {
        super.onServiceConnected(); connected=true; navigationProfile=null; CaptureSession.stop()
        accessibilityButtonController.registerAccessibilityButtonCallback(buttonCallback,handler)
        handler.removeCallbacks(tick); handler.post(tick)
    }
    override fun onAccessibilityEvent(event:AccessibilityEvent?) { if(event?.packageName?.toString()==CaptureSession.TARGET) { try { inspect() } catch(e:Exception) { CaptureSession.pause(StorageDiagnostics.captureMessage(e)) } } }
    private fun resetVisit() { lastRaw=""; lastOcr=""; visitId=null; screenEpoch++; screenSignature="" }
    private fun read(root:AccessibilityNodeInfo):Screen {
        var safe=true; var count=0
        fun walk(n:AccessibilityNodeInfo,depth:Int,path:List<Int>):UiNode? {
            if(!safe) return null
            if(++count>3000 || depth>80 || n.packageName?.toString()!=CaptureSession.TARGET) { safe=false; return null }
            if(!n.isVisibleToUser) return null
            if(n.isPassword || n.isEditable || n.className?.toString()?.contains("EditText")==true) { safe=false; return null }
            val lines=listOfNotNull(n.text?.toString(),n.contentDescription?.toString()).distinct().flatMap { it.lines().map(String::trim).filter(String::isNotEmpty) }
            if(lines.any(TransactionParser::isSensitive)) { safe=false; return null }
            val children=mutableListOf<UiNode>()
            for(i in 0 until n.childCount) {
                val child=n.getChild(i) ?: continue
                try { walk(child,depth+1,path+i)?.let { children.add(it) } } finally { child.recycle() }
                if(!safe) return null
            }
            val actions=n.actionList.map { it.id }
            return UiNode(path,n.viewIdResourceName.orEmpty(),n.className?.toString().orEmpty(),lines,
                n.isEnabled && n.isClickable && AccessibilityNodeInfo.ACTION_CLICK in actions,
                n.isEnabled && n.isScrollable, n.isEnabled && AccessibilityNodeInfo.ACTION_SCROLL_FORWARD in actions,children)
        }
        val tree=walk(root,0,emptyList())
        val lines=if(safe) tree?.texts().orEmpty() else emptyList()
        val history=safe && HistoryScanner.isHistory(lines)
        val page=if(history && tree!=null) HistoryScanner.scan(tree) else null
        return Screen(root.windowId,lines,safe && !history && TransactionParser.isDetail(lines),page,history)
    }
    private fun currentScreen():Screen? {
        val power=getSystemService(android.os.PowerManager::class.java)
        val lock=getSystemService(android.app.KeyguardManager::class.java)
        if(power?.isInteractive!=true || lock?.isKeyguardLocked!=false) return null
        val root=rootInActiveWindow ?: return null
        return try { if(root.packageName?.toString()!=CaptureSession.TARGET) null else read(root) } finally { root.recycle() }
    }
    private fun inspect() {
        if(previousGeneration!=CaptureSession.generation) { previousGeneration=CaptureSession.generation; seenTarget=false; armedAt=android.os.SystemClock.elapsedRealtime(); resetVisit(); savedRaw.clear(); qualification=NavigationQualification(); navigator=null; lastActionAt=0L }
        if(CaptureSession.state!=CaptureSession.State.ARMED && !CaptureSession.active()) return
        val screen=currentScreen()
        if(screen==null) {
            resetVisit(); if(seenTarget || CaptureSession.active()) CaptureSession.pause("Sedad a quitté le premier plan")
            else if(android.os.SystemClock.elapsedRealtime()-armedAt>30_000) CaptureSession.pause("Délai d’ouverture dépassé")
            return
        }
        seenTarget=true; CaptureSession.enter()
        if(CaptureSession.mode!=CaptureSession.Mode.MANUAL) {
            if(targetVersion()!="3.0.4") { navigationProfile=null; CaptureSession.pause("Version Sedad non qualifiée"); return }
            val page=screen.page
            if(page==null) { CaptureSession.pause("Historique non reconnu : aucune action. Ouvrez l’historique puis reprenez."); return }
            if(CaptureSession.mode==CaptureSession.Mode.QUALIFY) {
                navigationProfile=null
                val qualified=qualification.observe(page)
                if(qualified!=null) { navigationProfile=qualified; qualification=NavigationQualification(); CaptureSession.pause("Qualification locale réussie : revenez dans Exporter puis démarrez le mode automatique") }
                else CaptureSession.note(qualification.instruction())
                return
            }
            val profile=navigationProfile ?: run { CaptureSession.pause("Qualification locale obligatoire"); return }
            val engine=navigator ?: HistoryNavigator(profile).also { navigator=it }
            val now=android.os.SystemClock.elapsedRealtime()
            if(now-lastActionAt<400) return
            when(val decision=engine.next(page,now)) {
                is NavDecision.Stop -> CaptureSession.pause(decision.reason)
                is NavDecision.Wait -> Unit
                is NavDecision.Save -> { store.collect(decision.transaction); engine.saved(decision.transaction.reference); CaptureSession.note("Transaction enregistrée") }
                is NavDecision.Click -> { if(!performQualified(screen,page,decision.path,decision.key,decision.opening,false)) CaptureSession.pause("Clic refusé ou contexte modifié") else lastActionAt=now }
                is NavDecision.Scroll -> { if(!performQualified(screen,page,decision.path,"",false,true)) CaptureSession.pause("Défilement refusé : fin possible, exhaustivité non garantie") else lastActionAt=now }
            }
            return
        }
        if(screen.history) {
            resetVisit()
            val page=screen.page ?: run { CaptureSession.note("Cartes non isolables : aucun enregistrement"); return }
            val visibleRefs=mutableSetOf<String>()
            for(card in page.cards.filter { it.expanded }) {
                val t=card.transaction ?: continue
                visibleRefs.add(t.reference)
                if(savedRaw[t.reference]!=t.raw) { store.collect(t); savedRaw[t.reference]=t.raw }
            }
            savedRaw.keys.retainAll(visibleRefs)
            CaptureSession.note("Historique : ouvrez les cartes manuellement")
            return
        }
        savedRaw.clear()
        if(!screen.safe) { resetVisit(); CaptureSession.note("Écran non reconnu ou sensible : aucune collecte"); return }
        val raw=screen.lines.joinToString("\n")
        if(raw!=screenSignature) { screenEpoch++; screenSignature=raw; lastOcr="" }
        if(raw==lastRaw) return
        val t=TransactionParser.parse(raw) ?: run { CaptureSession.note("Détails insuffisants : OCR manuel si autorisé"); return }
        visitId=store.collect(t,visitId); lastRaw=raw; CaptureSession.note("Transaction collectée. Ouvrez le détail suivant.")
    }
    /** Reacquire the active root and verify the exact action target immediately before acting. */
    private fun performQualified(old:Screen, oldPage:HistoryPage, path:List<Int>, key:String, opening:Boolean, scrolling:Boolean):Boolean {
        if(!CaptureSession.active() || CaptureSession.mode!=CaptureSession.Mode.AUTO || targetVersion()!="3.0.4") return false
        val profile=navigationProfile ?: return false
        val power=getSystemService(android.os.PowerManager::class.java)
        val lock=getSystemService(android.app.KeyguardManager::class.java)
        if(power?.isInteractive!=true || lock?.isKeyguardLocked!=false) return false
        val root=rootInActiveWindow ?: return false
        val acquired=mutableListOf<AccessibilityNodeInfo>()
        try {
            if(root.packageName?.toString()!=CaptureSession.TARGET || root.windowId!=old.window) return false
            val fresh=read(root).page ?: return false
            if(fresh.filter!=oldPage.filter || fresh.keys!=oldPage.keys || !fresh.unique || fresh.list.identity()!=profile.list || fresh.cards.any { it.action?.identity()!=profile.header }) return false
            val expanded=fresh.cards.filter { it.expanded }
            val target=if(scrolling) {
                if(expanded.isNotEmpty() || !fresh.list.forward) return false
                fresh.list
            } else {
                val card=fresh.cards.singleOrNull { it.header.key==key } ?: return false
                if(opening && expanded.isNotEmpty() || !opening && (expanded.size!=1 || expanded.single().header.key!=key || card.transaction?.complete!=true || card.transaction?.fields()!=oldPage.cards.singleOrNull { it.header.key==key }?.transaction?.fields())) return false
                card.action ?: return false
            }
            if(target.path!=path) return false
            var node=root
            for(i in path) { val child=node.getChild(i) ?: return false; acquired.add(child); node=child }
            if(!node.refresh() || node.packageName?.toString()!=CaptureSession.TARGET || node.windowId!=old.window || !node.isVisibleToUser || !node.isEnabled || node.isPassword || node.isEditable || node.viewIdResourceName!=target.id || node.className?.toString()!=target.kind) return false
            val latest=rootInActiveWindow ?: return false
            try { if(latest.packageName?.toString()!=CaptureSession.TARGET || latest.windowId!=old.window || read(latest).page?.let { it.filter==fresh.filter && it.list==fresh.list && it.cards.map { c->c.expanded }==fresh.cards.map { c->c.expanded } }!=true) return false } finally { latest.recycle() }
            val action=if(scrolling) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_CLICK
            if(node.actionList.none { it.id==action } || !CaptureSession.active()) return false
            return node.performAction(action)
        } finally { acquired.asReversed().forEach { it.recycle() }; root.recycle() }
    }
    private fun requestOcr() {
        if(!CaptureSession.active() || CaptureSession.mode!=CaptureSession.Mode.MANUAL || !CaptureSession.ocrEnabled || busy) return
        if(Build.VERSION.SDK_INT<34) { CaptureSession.note("OCR de fenêtre réservé à Android 14+"); return }
        requestWindowOcr()
    }
    @androidx.annotation.RequiresApi(34)
    private fun requestWindowOcr() {
        val screen=currentScreen()?.takeIf { it.safe } ?: return
        val signature=screen.lines.joinToString("\n"); val epoch=screenEpoch; val generation=CaptureSession.generation
        fun stillSafe():Boolean = CaptureSession.active() && CaptureSession.generation==generation && screenEpoch==epoch && currentScreen()?.let { it.safe && it.window==screen.window && it.lines.joinToString("\n")==signature }==true
        busy=true
        try { takeScreenshotOfWindow(screen.window,mainExecutor,object:TakeScreenshotCallback {
            override fun onFailure(errorCode:Int) { busy=false; CaptureSession.note("OCR indisponible (code $errorCode). Aucune protection contournée.") }
            override fun onSuccess(result:ScreenshotResult) {
                val buffer=result.hardwareBuffer
                val bitmap=try { if(stillSafe()) { val hardware=Bitmap.wrapHardwareBuffer(buffer,result.colorSpace); try { hardware?.copy(Bitmap.Config.ARGB_8888,false) } finally { hardware?.recycle() } } else null } catch(_:Exception) { null } finally { buffer.close() }
                if(bitmap==null) { busy=false; return }
                recognizerUsed=true
                try { recognizer.process(InputImage.fromBitmap(bitmap,0))
                    .addOnSuccessListener { text ->
                        try { if(stillSafe() && !TransactionParser.isSensitive(text.text)) { val t=TransactionParser.parse(text.text,"OCR"); if(t!=null) { if(text.text!=lastOcr) { store.collect(t,visitId); lastOcr=text.text }; CaptureSession.note("OCR collecté : vérification obligatoire") } else CaptureSession.note("OCR insuffisant : aucune donnée enregistrée") } } catch(e:Exception) { CaptureSession.pause(StorageDiagnostics.captureMessage(e)) }
                    }.addOnFailureListener { CaptureSession.note("Échec OCR local") }
                    .addOnCompleteListener { bitmap.recycle(); busy=false }
                } catch(_:Exception) { bitmap.recycle(); busy=false; CaptureSession.note("OCR indisponible") }
            }
        }) } catch(_:Exception) { busy=false; CaptureSession.note("Capture de fenêtre refusée") }
    }
    override fun onUnbind(intent:android.content.Intent?):Boolean { connected=false; navigationProfile=null; CaptureSession.stop(); return super.onUnbind(intent) }
    override fun onInterrupt() { CaptureSession.pause("Service interrompu") }
    override fun onDestroy() { handler.removeCallbacks(tick); accessibilityButtonController.unregisterAccessibilityButtonCallback(buttonCallback); connected=false; navigationProfile=null; CaptureSession.stop(); if(recognizerUsed) recognizer.close(); super.onDestroy() }
}
