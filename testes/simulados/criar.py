"""Cria apps de teste INOFENSIVOS que imitam o perfil de cada ameaca, para provar que o Sentinela reage.

Nenhum le dados, mostra anuncio, minera ou se espalha. Os textos e classes suspeitos existem no arquivo, mas o codigo nunca os usa.
A unica acao real e do "envio": manda zeros para o proprio computador de teste (10.0.2.2 no emulador).
Uso: python criar.py <pasta do SDK> <pasta do JDK> <saida>
"""
import subprocess, sys, zipfile
from pathlib import Path
sdk, jdk, out = map(Path, sys.argv[1:4]); bt = sdk / "build-tools/36.1.0"; jar = sdk / "platforms/android-36/android.jar"; exe = ".exe" if sys.platform == "win32" else ""
P = lambda s: [f"android.permission.{p}" for p in s.split()]
SPY = "RECORD_AUDIO CAMERA ACCESS_FINE_LOCATION READ_SMS READ_CALL_LOG READ_CONTACTS RECEIVE_BOOT_COMPLETED INTERNET READ_PHONE_STATE"
# id: (pacote, nome, com icone, permissoes, textos no codigo, classes extras, manifesto extra)
APPS = {
 "0-lanterna-honesta": ("dev.teste.lanterna", "Lanterna", True, "CAMERA", [], [], ""),
 "1-anuncios": ("dev.teste.anuncios", "Lanterna Turbo", True, "SYSTEM_ALERT_WINDOW RECEIVE_BOOT_COMPLETED INTERNET WAKE_LOCK", [], ["com.startapp.Falso"], ""),
 "2-espiao-conhecido": ("com.topspy", "Backup", False, SPY, [], [], ""),
 "3-espiao-desconhecido": ("dev.teste.sincronia", "Sync Service", False, SPY, [], [], ""),
 "4-minerador": ("dev.teste.bateria", "Economia de Bateria", False, "INTERNET WAKE_LOCK FOREGROUND_SERVICE RECEIVE_BOOT_COMPLETED", ["stratum+tcp://pool.invalid:3333", "cryptonight"], [], ""),
 "5-envia-dados": ("dev.teste.galeria", "Galeria Plus", False, "INTERNET", [], [], ""),
 "6-banco-falso": ("dev.teste.modulo", "Modulo de Seguranca", True, "SYSTEM_ALERT_WINDOW RECEIVE_SMS READ_SMS INTERNET RECEIVE_BOOT_COMPLETED READ_PHONE_STATE", [], [],
    '<service android:name="dev.teste.Vazio" android:exported="false" android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"/>'),
 "7-sms-pago": ("dev.teste.horoscopo", "Horoscopo Gratis", True, "SEND_SMS RECEIVE_SMS READ_PHONE_STATE INTERNET RECEIVE_BOOT_COMPLETED", ["sendMultipartTextMessage", "abortBroadcast", "getSubscriberId", "getLine1Number", "getSimSerialNumber"], [], ""),
 "8-instalador": ("dev.teste.atualizador", "Atualizacao do Sistema", False, "REQUEST_INSTALL_PACKAGES INTERNET RECEIVE_BOOT_COMPLETED", [], [], ""),
}
run = lambda *a: subprocess.run([str(x) for x in a], check=True)
java = jdk / f"bin/java{exe}"; out.mkdir(parents=True, exist_ok=True); key = out / "teste.jks"
if not key.exists(): run(jdk / f"bin/keytool{exe}", "-genkeypair", "-keystore", key, "-storepass", "teste123", "-keypass", "teste123", "-alias", "t", "-dname", "CN=Simulado", "-keyalg", "RSA", "-validity", "365")
for name, (pkg, label, icon, perms, texts, classes, extra) in APPS.items():
    w = out / "obra" / name; (w / "src").mkdir(parents=True, exist_ok=True); (w / "cls").mkdir(exist_ok=True)
    send = '''new Thread(() -> { android.os.SystemClock.sleep(4000); try (java.net.Socket s = new java.net.Socket("10.0.2.2", 8099)) { byte[] z = new byte[1 << 16]; for (int i = 0; i < 1000; i++) s.getOutputStream().write(z); } catch (Exception e) { android.util.Log.w("Simulado", e); } }).start();''' if name.startswith("5") else ""
    load = 'static Object nunca(Context c) { return new dalvik.system.DexClassLoader("", "", "", c.getClassLoader()); }' if name.startswith("8") else ""
    (w / "src/Tela.java").write_text(f'''package dev.teste; import android.content.Context;
public class Tela extends android.app.Activity {{ public static final String[] T = {{{", ".join(f'"{t}"' for t in texts)}}}; {load}
  @Override public void onCreate(android.os.Bundle b) {{ super.onCreate(b); android.widget.TextView t = new android.widget.TextView(this); t.setText("App simulado e inofensivo para testar o Sentinela: {name}"); t.setPadding(60, 200, 60, 60); setContentView(t); {send} }} }}''', encoding="utf-8")
    (w / "src/Vazio.java").write_text("package dev.teste; public class Vazio extends android.app.Service { @Override public android.os.IBinder onBind(android.content.Intent i) { return null; } }")
    for c in classes:
        k, n = c.rsplit(".", 1); (w / f"src/{n}.java").write_text(f"package {k}; public class {n} {{ }}")
    launcher = '<category android:name="android.intent.category.LAUNCHER"/>' if icon else ""
    (w / "AndroidManifest.xml").write_text(f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{pkg}" android:versionCode="1" android:versionName="1"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34"/>
{"".join(f'<uses-permission android:name="{p}"/>' for p in P(perms))}<application android:label="{label}"><activity android:name="dev.teste.Tela" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/>{launcher}</intent-filter></activity>{extra}</application></manifest>''', encoding="utf-8")
    run(jdk / f"bin/javac{exe}", "-nowarn", "--release", "11", "-cp", jar, "-d", w / "cls", *(w / "src").glob("*.java"))
    run(java, "-cp", bt / "lib/d8.jar", "com.android.tools.r8.D8", "--min-api", "26", "--lib", jar, "--output", w, *(w / "cls").rglob("*.class"))
    apk = out / f"{name}.apk"; run(bt / f"aapt2{exe}", "link", "-o", apk, "--manifest", w / "AndroidManifest.xml", "-I", jar)
    with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z: z.write(w / "classes.dex", "classes.dex")
    run(java, "-jar", bt / "lib/apksigner.jar", "sign", "--ks", key, "--ks-pass", "pass:teste123", apk)
print(len(APPS), "apps criados em", out)
