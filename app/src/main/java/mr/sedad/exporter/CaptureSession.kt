package mr.sedad.exporter

// Ephemeral consent: process death and service disconnect never rearm extraction.
object CaptureSession {
    const val TARGET="mr.digi.sedad"
    enum class Mode { MANUAL, QUALIFY, AUTO }
    var mode=Mode.MANUAL; private set
    enum class State { STOPPED, ARMED, RUNNING, PAUSED }
    var state=State.STOPPED; private set
    var generation=0L; private set
    var ocrEnabled=false; private set
    var status="Collecte arrêtée"; private set
    fun arm(ocr:Boolean, selected:Mode=Mode.MANUAL) { generation++; mode=selected; ocrEnabled=ocr; state=State.ARMED; status="En attente de Sedad" }
    fun enter() { if(state==State.ARMED) { state=State.RUNNING; status="Sedad au premier plan" } }
    fun pause(reason:String="Collecte en pause") { generation++; state=State.PAUSED; status=reason }
    fun stop() { generation++; mode=Mode.MANUAL; ocrEnabled=false; state=State.STOPPED; status="Collecte arrêtée" }
    fun note(message:String) { status=message }
    fun active()=state==State.RUNNING
}
