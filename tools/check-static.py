from pathlib import Path
import xml.etree.ElementTree as E
root=Path(__file__).resolve().parents[1]
base=root/'app/src/main'
for p in base.rglob('*.xml'): E.parse(p)
# Conservative project preflight for Android string escaping, not a replacement for AAPT2.
def android_string_issues(value):
    issues=[]
    quoted=False
    i=0
    while i<len(value):
        c=value[i]
        if c=="\\":
            if i+1==len(value):
                issues.append("trailing backslash"); break
            nxt=value[i+1]
            if nxt=='u':
                digits=value[i+2:i+6]
                if len(digits)!=4 or any(d not in '0123456789abcdefABCDEF' for d in digits):
                    issues.append("invalid unicode escape")
                i+=6; continue
            if nxt not in "ntr\\'\"@?#": issues.append("unrecognized escape: "+nxt)
            i+=2; continue
        if c=='"': quoted=not quoted
        if c=="'" and not quoted: issues.append("unescaped apostrophe")
        i+=1
    if quoted: issues.append("unbalanced double quotes")
    return issues

# RED regression: the exact original defective sequence must be rejected.
assert android_string_issues("l'utilisateur")==["unescaped apostrophe"]
assert not android_string_issues(r"l\'utilisateur")
assert not android_string_issues(chr(34)+"l'utilisateur"+chr(34))
assert android_string_issues(r"bad \u123Z")==["invalid unicode escape"]
assert not android_string_issues(r"valid \u00E9")
for p in sorted((base/'res').glob('values*/*.xml')):
    for node in E.parse(p).getroot().iter('string'):
        issues=android_string_issues(''.join(node.itertext()))
        assert not issues, f"{p}: {node.get('name')}: {', '.join(issues)}"
print('PASS: garde-fou ressources texte Android (apostrophes, guillemets, échappements Unicode).')
ns='{http://schemas.android.com/apk/res/android}'
m=E.parse(base/'AndroidManifest.xml').getroot(); a=m.find('application'); s=a.find('service')
assert a.get(ns+'allowBackup')=='false'
assert s.get(ns+'permission')=='android.permission.BIND_ACCESSIBILITY_SERVICE'
assert m.find('queries/package').get(ns+'name')=='mr.digi.sedad'
for p in m.findall('uses-permission'): assert p.get('{http://schemas.android.com/tools}node')=='remove'
x=E.parse(base/'res/xml/accessibility_service_config.xml').getroot()
assert x.get(ns+'packageNames')=='mr.digi.sedad' and x.get(ns+'canPerformGestures')=='false'
src=(base/'java/mr/sedad/exporter/SedadAccessibilityService.kt').read_text()
for forbidden in ('performGlobalAction(', 'dispatchGesture(', 'takeScreenshot(', 'MediaProjection'):
    assert forbidden not in src, forbidden
assert 'takeScreenshotOfWindow(' in src and 'stillSafe()' in src
assert src.count('node.performAction(action)')==1 and src.count('performAction(')==1
assert 'private fun performQualified(' in src and 'ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_CLICK' in src
assert 'targetVersion()!="3.0.4"' in src and 'CaptureSession.Mode.AUTO' in src
assert 'flagReportViewIds' in x.get(ns+'accessibilityFlags')
print('PASS: XML, restrictions déclarées, point unique de navigation contrôlée, aucun geste/global action, capture de fenêtre conditionnelle.')
print('Non vérifié : manifeste fusionné, APK, comportement Android réel.')
