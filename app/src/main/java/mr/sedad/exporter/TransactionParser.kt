package mr.sedad.exporter

import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

object TransactionParser {
    fun digits(s: String) = s.map { c -> when(c) { in '٠'..'٩' -> '0' + (c-'٠'); in '۰'..'۹' -> '0' + (c-'۰'); '\u066b' -> '.'; '\u066c' -> ' '; else -> c } }.joinToString("")
    fun fold(s: String) = Normalizer.normalize(digits(s), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}|[\\u200e\\u200f\\u061c]"), "").lowercase(Locale.ROOT).trim()
    private val aliases = linkedMapOf(
        "reference" to listOf("référence de transaction", "numéro de transaction", "n° de transaction", "id transaction", "référence", "reference", "numéro", "رقم العملية", "رقم المعاملة", "مرجع العملية", "المرجع"),
        "date" to listOf("date et heure", "date de transaction", "date", "التاريخ والوقت", "تاريخ العملية", "التاريخ"),
        "heure" to listOf("heure", "الوقت", "الساعة"),
        "type" to listOf("type de transaction", "type", "نوع العملية", "نوع المعاملة", "النوع"),
        "montant" to listOf("montant de transaction", "montant", "المبلغ", "مبلغ العملية"),
        "devise" to listOf("devise", "العملة"),
        "telephone_expediteur" to listOf("téléphone de l'expéditeur", "téléphone expéditeur", "numéro expéditeur", "numéro origine", "هاتف المرسل", "رقم المرسل"),
        "telephone_beneficiaire" to listOf("téléphone du bénéficiaire", "téléphone bénéficiaire", "numéro bénéficiaire", "هاتف المستفيد", "رقم المستفيد"),
        "expediteur" to listOf("nom de l'expéditeur", "nom expéditeur", "expéditeur", "origine", "اسم المرسل", "المرسل"),
        "beneficiaire" to listOf("nom du bénéficiaire", "nom bénéficiaire", "bénéficiaire", "اسم المستفيد", "المستفيد"),
        "commission" to listOf("commission", "العمولة"), "TOF" to listOf("TOF"), "TTE" to listOf("TTE"),
        "statut" to listOf("statut", "état de transaction", "état", "حالة العملية", "الحالة"))
    private val labels = aliases.flatMap { (k,v) -> v.map { fold(it) to k } }.sortedByDescending { it.first.length }
    private val sensitive = Regex("\\b(pin|otp|password|mot de passe|code secret|code de validation|code de verification|code de securite|code d.activation|code d.authentification|mot de connexion|connexion|se connecter|identifiant|login|authentification|confirmer le transfert|confirmer le paiement|valider le paiement)\\b|كلمة المرور|الرمز السري|رمز التحقق|رمز التأكيد|تسجيل الدخول|تأكيد التحويل|تأكيد الدفع|رمز المرور|الرقم السري|رمز التفعيل")
    fun isSensitive(text: String) = sensitive.containsMatchIn(fold(text))
    private val headers = setOf("détails de la transaction", "détail de transaction", "détails transaction", "détail transaction", "détail de la transaction", "détails de transaction", "détails de l'opération", "détail de l'opération", "تفاصيل العملية", "تفاصيل المعاملة").map(::fold).toSet()
    fun isDetail(lines: List<String>) = lines.any { fold(it) in headers } && !isSensitive(lines.joinToString("\n"))
    private val dateRx = Regex("(?<!\\d)(?:\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}|\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{4})(?!\\d)")
    private val timeRx = Regex("(?<!\\d)([01]?\\d|2[0-3]):([0-5]\\d)(?::([0-5]\\d))?(?!\\d)")
    fun date(s: String): String {
        val match = dateRx.find(digits(s))?.value ?: return ""
        val value = match.replace('.', '/').replace('-', '/')
        val pattern = if (value.substringBefore('/').length == 4) "uuuu/M/d" else "d/M/uuuu"
        return runCatching { LocalDate.parse(value, DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT)).toString() }.getOrDefault("")
    }
    fun time(s: String): String = timeRx.find(digits(s))?.let { it.groupValues[1].padStart(2,'0')+":"+it.groupValues[2]+ if(it.groupValues[3].isNotEmpty()) ":"+it.groupValues[3] else "" }.orEmpty()
    // Reject ambiguous single separators with three trailing digits rather than guessing.
    fun amount(s: String): String {
        var n = digits(s).replace(Regex("(?i)MRU|أوقية|اوقية|UM"), "").trim().replace('\u00a0',' ').replace('\u202f',' ')
        n = n.replace(Regex("^([+-])\\s+"), "$1")
        if (!n.matches(Regex("[+-]?[0-9][0-9 ,.'’]*"))) return ""
        if (n.contains(' ') || n.contains('\'') || n.contains('’')) {
            val grouped = Regex("[+-]?\\d{1,3}(?:[ '’]\\d{3})+(?:[.,]\\d{1,2})?")
            if (!grouped.matches(n)) return ""
            n = n.replace(Regex("[ '’]"), "")
        }
        if (n.contains('.') && n.contains(',')) {
            val dec = if(n.lastIndexOf('.') > n.lastIndexOf(',')) '.' else ','
            val sep = if(dec == '.') ',' else '.'
            val p = n.split(dec)
            if(p.size != 2 || !p[0].matches(Regex("[+-]?\\d{1,3}(?:${Regex.escape(sep.toString())}\\d{3})+")) || !p[1].matches(Regex("\\d{1,2}"))) return ""
            n = p[0].replace(sep.toString(), "") + "." + p[1]
        } else if (n.contains('.') || n.contains(',')) {
            val sep = if(n.contains('.')) '.' else ','; val p = n.split(sep)
            if(p.size == 2 && p[1].length in 1..2) n = p[0]+"."+p[1]
            else if(p.size >= 3 && p[0].removePrefix("+").removePrefix("-").length in 1..3 && p.drop(1).all { it.length == 3 }) n = p.joinToString("")
            else return ""
        }
        return n.toBigDecimalOrNull()?.toPlainString()?.let { if(n.startsWith("+") && !it.startsWith("-")) "+$it" else it }.orEmpty()
    }
    fun phone(s: String): String {
        val n = digits(s).trim().replace(Regex("[ .()\\-]"), "")
        return n.takeIf { it.matches(Regex("\\+?\\d{8,15}")) }.orEmpty()
    }
    private fun label(line: String): Pair<String,String>? {
        val colon = line.indexOfFirst { it == ':' || it == '：' }
        val key = fold(if(colon >= 0) line.substring(0,colon) else line)
        labels.firstOrNull { it.first == key }?.let { return it.second to if(colon>=0) line.substring(colon+1).trim() else "" }
        // Inline labels without punctuation: split original at a whitespace boundary.
        for (i in line.indices.reversed()) if(line[i].isWhitespace()) {
            labels.firstOrNull { it.first == fold(line.substring(0,i)) }?.let { return it.second to line.substring(i).trim().trimStart(':','：').trim() }
        }
        return null
    }
    fun parse(raw: String, source: String = "ACCESSIBILITE"): Transaction? {
        if (isSensitive(raw)) return null
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val f = linkedMapOf<String,String>(); val conflicts = mutableSetOf<String>()
        var originalDate = ""
        fun put(k:String,v:String) { if(v.isBlank()) return; if(f[k]?.let { it != v } == true) { conflicts.add(k); f.remove(k) } else if(k !in conflicts) f[k]=v }
        for(i in lines.indices) {
            val (k,inline) = label(lines[i]) ?: continue
            val v = inline.ifBlank { lines.getOrNull(i+1)?.takeIf { label(it)==null && fold(it) !in headers }.orEmpty() }
            if(v.isBlank()) continue
            when(k) {
                "date" -> { if(originalDate.isBlank()) originalDate=v; put(k,date(v)); put("heure",time(v)) }
                "heure" -> put(k,time(v))
                "montant","commission","TOF","TTE" -> { put(k,amount(v)); if(Regex("(?i)\\bMRU\\b").containsMatchIn(v)) put("devise","MRU") }
                "telephone_expediteur","telephone_beneficiaire" -> put(k,phone(v))
                "reference" -> put(k,digits(v).takeIf { it.matches(Regex("[\\p{L}\\d][\\p{L}\\d_./-]{0,99}")) }.orEmpty())
                "devise" -> put(k,if(fold(v)=="mru") "MRU" else v)
                else -> put(k,v)
            }
        }
        if(f["reference"].isNullOrBlank() && (f["montant"].isNullOrBlank() || f["date"].isNullOrBlank())) return null
        val conf = Transaction().fields().keys.associateWith { if(it in conflicts) "CONFLIT" else if(f[it].isNullOrBlank()) "INCONNU" else if(source=="OCR") "INCERTAIN" else "ELEVE" }
        return Transaction(originalDate=originalDate, source=source, raw=if(source=="OCR") "" else raw, rawOcr=if(source=="OCR") raw else "", confidence=conf).withFields(f)
    }
}
