# Copyright (c) 2026 Tarek Wasfy
from pathlib import Path
import shutil
import sys
import re
repo_root = Path(sys.argv[1]).resolve()
app = Path('app')
src = app/'src/dev/idroid/panel'
authored = repo_root/'app/src/main/java/dev/macdroid/s21'
runtime = app/'libs/runtime'
runtime.mkdir(parents=True,exist_ok=True)
xz = repo_root/'upstream/xz-java/xz-1.10.jar'
import hashlib
assert hashlib.sha256(xz.read_bytes()).hexdigest() == '95c63c1a55b22dd6453890a419cc1a640f790bbf7d8ae82db1e30aefefb08888'
shutil.copy(xz,runtime)
shutil.copy(authored/'HomeActivity.java',src)
shutil.copy(authored/'MacDroidPanelControl.java',src)
license_asset = app/'assets/third_party_licenses/xcodes-MIT.txt'
license_asset.parent.mkdir(parents=True, exist_ok=True)
shutil.copy(repo_root/'THIRD_PARTY_LICENSES/xcodes-MIT.txt',license_asset)
shutil.copy(repo_root/'app/assets/xcodes-patched-arm64.zip',app/'assets/xcodes-patched-arm64.zip')
shutil.copy(repo_root/'build/local-mcp/workspace-mcp-darwin-arm64',app/'assets/workspace-mcp-darwin-arm64')
shutil.copy(repo_root/'build/guest-worker/guest-worker-darwin-arm64',app/'assets/guest-worker-darwin-arm64')
shutil.copy(repo_root/'tools/guest-worker/install-metal.py',app/'assets/install-metal.py')
shutil.copy(repo_root/'tools/guest-worker/install-privileged-mcp.sh',app/'assets/install-privileged-mcp.sh')
shutil.copy(repo_root/'tools/guest-worker/privileged-mcp.plist',app/'assets/privileged-mcp.plist')
shutil.copy(repo_root/'build/deps/7zip/7zz',app/'assets/7zz')
shutil.copy(repo_root/'THIRD_PARTY_LICENSES/7zip-License.txt',app/'assets/third_party_licenses/7zip-License.txt')
shutil.copy(repo_root/'upstream/local-workspace-mcp/LICENSE',app/'assets/third_party_licenses/local-workspace-mcp-MIT.txt')
diagnostics = app/'assets/diagnostics'
diagnostics.mkdir(parents=True,exist_ok=True)
shutil.copy(repo_root/'tools/guest-probes/fsevents.c',diagnostics)
shutil.copy(repo_root/'tools/guest-probes/check-fsevents.sh',diagnostics/'check.sh')
def change(path, old, new):
    data = path.read_text()
    assert old in data,old
    path.write_text(data.replace(old,new))
change(src/'PanelLink.java','socket = s;\n                    output = out;',
       'socket = s;\n                    MacDroidPanelControl.connected(this);\n                    output = out;')
change(src/'PanelLink.java','socket = null;\n                    output = null;',
       'MacDroidPanelControl.disconnected(this);\n                    socket = null;\n                    output = null;')
change(src/'Device.java','d = PHONE;', 'd = MAC;')
change(src/'Device.java','{PHONE, PAD, MAC, WATCH}', '{MAC}')
manifest = app/'AndroidManifest.xml'
change(manifest,'<application', '<application android:networkSecurityConfig="@xml/macdroid_network_security"')
network=app/'res/xml/macdroid_network_security.xml'
network.write_text('''<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="false" />
    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="false">127.0.0.1</domain>
    </domain-config>
</network-security-config>
''')
change(manifest,'android:label="iDroid"','android:label="MacDroid - XcodeServer"')
change(manifest,'@mipmap/ic_launcher','@drawable/macdroid')
for suffix in ['logs','files','privilege','settings','shizuku']:
    change(manifest,'dev.idroid.panel.'+suffix,'dev.macdroid.s21.'+suffix)
for name in ['LogProvider','IosFiles','PrivilegeBinderProvider']:
    change(src/(name+'.java'),'AUTHORITY = "dev.idroid.panel.', 'AUTHORITY = "dev.macdroid.s21.')
change(app/'res/xml/shortcuts.xml','targetPackage="dev.idroid.panel"','targetPackage="dev.macdroid.s21"')
data=manifest.read_text()
start=data.index('            <intent-filter>')
end=data.index('        </activity>',start)
launcher=data[start:end]
data=data[:start]+data[end:]
manifest.write_text(data.replace('        <activity\n            android:name=".MainActivity"', '''        <activity android:name=".HomeActivity" android:exported="true" android:theme="@style/Theme.Idroid">
'''+launcher+'''        </activity>
        <activity
            android:name=".MainActivity"'''))
shutil.copy(repo_root/'tools/android/macdroid.xml',app/'res/drawable')
adaptive = app/'res/drawable-v26'
adaptive.mkdir(exist_ok=True)
(adaptive/'launcher_macdroid.xml').write_text("""<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@android:color/black"/>
    <foreground android:drawable="@drawable/macdroid"/>
</adaptive-icon>""")
change(manifest,'@drawable/macdroid','@drawable/launcher_macdroid')
for name in ['BuildProvider.java','BuildEngine.java','DemoTools.java','GuestTerminalActivity.java','XipExpander.java','CpioExtractor.java','LocalMcpService.java','GuestRestartGuard.java','GuestDiagnostics.java','GuestBuildWorker.java','MetalAssets.java']:
    shutil.copy(authored/name,src)
change(src/'Kernel.java', '''                    if (!unexpectedExit) {
                        ++generation;''', '''                    if (restart && !GuestRestartGuard.allow(android.os.SystemClock.elapsedRealtime())) {
                        restart = false;
                        Log.e(TAG, "Guest automatic restart stopped after repeated rapid restarts");
                    }
                    if (!unexpectedExit) {
                        ++generation;''')
shutil.copy(authored/'NetworkBuildService.java',src)
shutil.copy(authored/'WorkflowService.java',src)
shutil.copy(authored/'WorkflowActivity.java',src)
shutil.copy(authored/'WorkflowScheduler.java',src)
# Copyright (c) 2026 Tarek Wasfy
# If macOS cannot start its GPU host, preserve the normal boot by recording
# the explicitly slower CPU path. Do not override a developer GPU request.
change(src/'Kernel.java', '''        boolean cpuDisplay = gpu.isEmpty() || gpu.contains("--gpu-only");
        if (cpuDisplay && !safe && program.isEmpty() && !Gpu.cpuAllowed(c, home)
                && !BootStats.requestsGpu(withProgram(extra))) {''', '''        boolean cpuDisplay = gpu.isEmpty() || gpu.contains("--gpu-only");
        if (device == Device.MAC && cpuDisplay && !safe && program.isEmpty()
                && !Gpu.cpuAllowed(c, home) && !BootStats.requestsGpu(withProgram(extra))) {
            Gpu.chooseCpu(c, true);
            Log.w(TAG, "macOS GPU unavailable; enabling CPU rendering fallback");
        }
        if (cpuDisplay && !safe && program.isEmpty() && !Gpu.cpuAllowed(c, home)
                && !BootStats.requestsGpu(withProgram(extra))) {''')
change(src/'DownloadService.java', '''                        if (!cancelled) installing.run();''', '''                        if (!cancelled && installing.run()) Setup.markDone(this);''')
change(manifest,'<application','<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"/>\n    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED"/>\n    <application')
change(manifest,'</application>', '''    <provider android:name=".BuildProvider" android:authorities="dev.macdroid.s21.build"
            android:exported="true" android:grantUriPermissions="false" android:permission="android.permission.DUMP"/>
    <activity android:name=".GuestTerminalActivity" android:exported="false" android:screenOrientation="unspecified" />
    <service android:name=".NetworkBuildService" android:exported="false" android:foregroundServiceType="connectedDevice"/>
    <service android:name=".WorkflowService" android:exported="false" android:foregroundServiceType="connectedDevice"/>
    <service android:name=".WorkflowScheduler" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="true"/>
    <activity android:name=".WorkflowActivity" android:exported="false"/>
    </application>''')
for pref in ['KEY','GUEST_KEY']:
    change(src/'AppLanguage.java','getString('+pref+', "")','getString('+pref+', "en-US")')

# MacDroid owns its release lifecycle. Keep only the version lookup and external
# license viewer used by the upstream Settings page.
for name in ['MainActivity.java', 'SetupActivity.java']:
    path = src/name
    path.write_text(re.sub(r'^ +UpdateCheck\.onLaunch.*\n','',path.read_text(),flags=re.M))
for name in ['UpdateSite.java','UpdateFeed.java','UpdateCheck.java']:
    (src/name).unlink()
shutil.copy(authored/'AppInfo.java',src)
shutil.copy(authored/'ReleaseChecker.java',src)
change(src/'ExitReport.java','UpdateCheck.currentVersion','AppInfo.currentVersion')
change(src/'ExitReport.java','"iDroid "', '"MacDroid "')
change(src/'FirmwareDownload.java','members iDroid needs','members MacDroid needs')
settings = src/'SettingsActivity.java'
data = settings.read_text()
def omit(start, end):
    global data
    a = data.index(start)
    b = data.index(end,a)
    data = data[:a]+data[b:]

omit('    static final String SITE =','    static final String SOURCE =')
omit('        indexSetting(R.string.settings_update,','        indexSetting(R.string.settings_licenses,')
omit('            Button releasesBtn =','            releasesBtn.setLayoutParams(relLp);')
omit('        updateDetail = row(', '        paragraph(getString(R.string.about_body))')
omit('        row(g, getString(R.string.about_site)', '        row(g, getString(R.string.settings_licenses)')
omit('    private void checkUpdate()', '    /** Read only when opened.')
omit('    private void feedback()', '    /** This device and app,')
data = re.sub(r'        indexSetting\(R.string.settings_feedback,.*?\);\n','',data,flags=re.S)
data = re.sub(r'^.*(?:static final String SOURCE =|releasesBtn.setLayoutParams|R.string.settings_feedback|R.string.settings_beta|R.string.about_trademark).*\n','',data,flags=re.M)
data = data.replace('updateDetail, logsDetail','logsDetail').replace('updateDetail = logsDetail','logsDetail')
data = data.replace('boolean checking, collecting','boolean collecting')
data = data.replace('UpdateCheck.', 'AppInfo.').replace('"iDroid"','"MacDroid"').replace('iDroid/', 'MacDroid/').replace('- iDroid:', '- MacDroid:')
data = data.replace('R.drawable.ic_ui_home_update','R.drawable.ic_ui_info')
data = data.replace('        LinearLayout g = group(null);\n        paragraph(getString(R.string.about_body));\n        g = group(null);',
                    '        paragraph(getString(R.string.about_body));\n        LinearLayout g = group(null);')
settings.write_text(data)
desktop = src/'MacDesktop.java'
desktop.write_text(re.sub(r'^.*SCRCPY_RELEASES_URL.*\n','',desktop.read_text(),flags=re.M))

# Use the English Android interface consistently, including the inherited setup flow.
for folder in (app/'res').glob('values-*'):
    if folder.name.startswith('values-b+') or re.fullmatch(r'values-[a-z]{2}(-r[A-Z]{2})?',folder.name):
        shutil.rmtree(folder)
for path in (app/'res').glob('values*/*.xml'):
    text = path.read_text().replace('iDroid','MacDroid')
    text = re.sub(r'    <string name="(?:settings_update|settings_beta\w*|about_(?:site|source|releases|trademark)|update_\w+|settings_feedback\w*|feedback_\w+|mac_desktop_setup_releases)">.*?</string>\n','',text,flags=re.S)
    for key, value in {
        'settings_cat_about':'About MacDroid',
        'welcome_body':'Set up a separate Mac guest on your Android device.',
        'about_body':'MacDroid - XcodeServer turns an Android device into a remote Xcode build host controlled from your Mac over authorized ADB.',
        'about_firmware':'Apple software is supplied separately and subject to its own license. MacDroid is independent of Apple and Google.'
    }.items():
        text = re.sub('(<string name="'+key+'">).*?(</string>)',r'\g<1>'+value+r'\g<2>',text,flags=re.S)
    path.write_text(text)
change(settings,'R.string.update_later','android.R.string.cancel')
change(src/'IosFiles.java','R.mipmap.ic_launcher','R.drawable.launcher_macdroid')
change(app/'res/values/strings.xml','Feedback and diagnostics','Diagnostics')
change(src/'DownloadService.java','iDroid:download','MacDroid:download')
change(app/'res/values/mac_desktop.xml',
       'If your Linux distribution ships an older scrcpy (&lt; 3.3), download the latest release from GitHub.',
       'Use scrcpy 3.3 or later on Linux.')
change(app/'res/values/strings.xml',' (github.com/Sileo and apt.procurs.us)','')
(app/'res/values/update.xml').unlink()
