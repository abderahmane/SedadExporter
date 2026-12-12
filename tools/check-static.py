from pathlib import Path
import xml.etree.ElementTree as E
root=Path(__file__).resolve().parents[1]
base=root/'app/src/main'
for p in base.rglob('*.xml'): E.parse(p)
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
