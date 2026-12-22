#!/usr/bin/env python3
"""GoMuse manual native APK build (no Gradle): aapt2 -> kotlinc ->
javac (R.java) -> d8 -> zipalign -> apksigner.
Zero dependencies, zero native libs, INTERNET permission only (per-slot
Claude login WebViews): same APK runs on
x86_64 LDPlayer (Android 9) and arm64 phones. minSdk 28, target 35.
Signing keystore/passwords live in keys/ (outside any source archive),
read from key.properties into env vars, never printed or on argv.
First builds an internal minimal smoke APK (same package/signing/
packaging, one plain screen) to prove the pipeline, then the app.
"""
import os, shutil, subprocess, sys, zipfile
from pathlib import Path

ROOT = Path(__file__).parent
HOME = Path.home()
JDK = Path(os.environ.get("FALFUL_JDK", HOME / "workspace/tools/jdk-17.0.21.1+2"))
SDK = Path(os.environ.get("ANDROID_HOME", HOME / "workspace/android-sdk"))
BT = SDK / "build-tools/35.0.0"
ANDROID_JAR = SDK / "platforms/android-35/android.jar"
KOTLINC = Path(os.environ.get("FALFUL_KOTLINC", HOME / "workspace/tools/kotlinc/bin/kotlinc"))
KOTLIN_STDLIB = Path(os.environ.get("FALFUL_KOTLIN_STDLIB", HOME / "workspace/tools/kotlinc/lib/kotlin-stdlib.jar"))
KEY_PROPS = Path(os.environ.get("HIMUSE_KEY_PROPS", HOME / "workspace/himuse/keys/key.properties"))
WORK = ROOT / "build"
VERSION_CODE = os.environ.get("HIMUSE_VERSION_CODE", "11")
VERSION_NAME = os.environ.get("HIMUSE_VERSION_NAME", "0.4.3")

TMP = ROOT / "build" / "tmp"
TMP.mkdir(parents=True, exist_ok=True)
ENV = {**os.environ, "JAVA_HOME": str(JDK), "TMPDIR": str(TMP),
       "JAVA_TOOL_OPTIONS": f"-Djava.io.tmpdir={TMP}",
       "PATH": str(JDK / "bin") + ":" + os.environ.get("PATH", "")}

def run(cmd, env=None):
    print("+", " ".join(str(c) for c in cmd[:5]), "..." if len(cmd) > 5 else "")
    r = subprocess.run([str(c) for c in cmd], capture_output=True,
                       text=True, env=env or ENV)
    if r.returncode != 0:
        print(r.stdout[-3000:]); print(r.stderr[-3000:], file=sys.stderr)
        raise SystemExit(f"FAILED: {cmd[0]}")
    return r

def build_apk(name, kotlin_sources, out_apk):
    work = WORK / name
    shutil.rmtree(work, ignore_errors=True)
    work.mkdir(parents=True)
    res_dir = ROOT / "app/src/main/res"
    manifest = ROOT / "app/src/main/AndroidManifest.xml"
    compiled = work / "res.zip"
    run([BT / "aapt2", "compile", "--dir", res_dir, "-o", compiled])
    linked = work / "linked.apk"
    gen = work / "gen"; gen.mkdir()
    run([BT / "aapt2", "link", "-o", linked, "-I", ANDROID_JAR,
         "--manifest", manifest, "--java", gen,
         "--min-sdk-version", "28", "--target-sdk-version", "35",
         "--version-code", VERSION_CODE, "--version-name", VERSION_NAME,
         compiled])
    classes = work / "classes"; classes.mkdir()
    r_sources = list(gen.rglob("R.java"))
    # kotlinc reads Java sources for symbols (R) but emits no bytecode
    # for them; javac below compiles R.java into classes.
    run([KOTLINC, "-classpath", f"{ANDROID_JAR}:{KOTLIN_STDLIB}",
         "-d", classes, "-jvm-target", "1.8"] + kotlin_sources + r_sources)
    if r_sources:
        run([JDK / "bin/javac", "-classpath", str(ANDROID_JAR),
             "-d", classes] + r_sources)
    app_jar = work / "app-classes.jar"
    with zipfile.ZipFile(app_jar, "w") as z:
        for f in classes.rglob("*.class"):
            z.write(f, str(f.relative_to(classes)))
    dexdir = work / "dex"; dexdir.mkdir()
    run([BT / "d8", "--release", "--min-api", "28", "--lib", ANDROID_JAR,
         "--output", dexdir, app_jar, KOTLIN_STDLIB])
    unsigned = work / "unsigned.apk"
    with zipfile.ZipFile(linked) as zin, zipfile.ZipFile(
            unsigned, "w", zipfile.ZIP_DEFLATED) as zout:
        for item in zin.infolist():
            # Preserve aapt2's per-entry compression. v0.2.0 bug:
            # recompressing everything deflated res/raw/*.wav, and
            # SoundPool.load(resId) requires uncompressed raw
            # resources -> NotFoundException in GameView init ->
            # crash on every launch. resources.arsc must also stay
            # stored (Android 11+ install rule).
            ctype = item.compress_type
            if item.filename == "resources.arsc":
                ctype = zipfile.ZIP_STORED
            zout.writestr(item.filename, zin.read(item.filename),
                          compress_type=ctype)
        for dex in sorted(dexdir.glob("classes*.dex")):
            zout.write(dex, dex.name)
    # Regression check: raw resources + arsc must be STORED.
    with zipfile.ZipFile(unsigned) as z:
        for item in z.infolist():
            if item.filename == "resources.arsc" or \
                    item.filename.startswith("res/raw/") and item.filename.endswith(".wav"):
                assert item.compress_type == zipfile.ZIP_STORED, \
                    f"{item.filename} must be STORED, got {item.compress_type}"
    print("STORED-ENTRY CHECK OK (resources.arsc + res/raw/*)")
    aligned = work / "aligned.apk"
    run([BT / "zipalign", "-f", "-p", "4", unsigned, aligned])
    props = {}
    for line in KEY_PROPS.read_text().splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()
    env2 = dict(ENV)
    env2["BN_STORE_PW"] = props["storePassword"]
    env2["BN_KEY_PW"] = props["keyPassword"]
    run([BT / "apksigner", "sign", "--v1-signing-enabled", "true",
         "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
         "--ks", props["storeFile"],
         "--ks-key-alias", props["keyAlias"],
         "--ks-pass", "env:BN_STORE_PW", "--key-pass", "env:BN_KEY_PW",
         "--out", out_apk, aligned], env=env2)
    print("APK:", out_apk, out_apk.stat().st_size // 1024, "KB")
    return out_apk

def main():
    WORK.mkdir(exist_ok=True)
    # 1. minimal smoke APK: same package/signing/packaging, plain screen
    smoke_src = WORK / "smoke-src"
    shutil.rmtree(smoke_src, ignore_errors=True)
    smoke_src.mkdir(parents=True)
    (smoke_src / "MainActivity.kt").write_text(
        "package app.himuse.office\n"
        "import android.app.Activity\n"
        "import android.os.Bundle\n"
        "import android.widget.TextView\n"
        "class MainActivity : Activity() {\n"
        "  override fun onCreate(b: Bundle?) { super.onCreate(b)\n"
        "    val t = TextView(this); t.text = \"GoMuse smoke OK\"\n"
        "    t.textSize = 24f; setContentView(t) }\n"
        "}\n")
    smoke_apk = build_apk("smoke", [smoke_src / "MainActivity.kt"],
                          WORK / "smoke.apk")
    # verify smoke pipeline statically
    run([BT / "apksigner", "verify", "--verbose", smoke_apk])
    run([BT / "zipalign", "-c", "-p", "4", smoke_apk])
    print("SMOKE PIPELINE OK (static):", smoke_apk)
    # 2. full game
    sources = list((ROOT / "app/src/main/kotlin").rglob("*.kt"))
    out = Path(os.environ.get("HIMUSE_OUT_APK", HOME / f"workspace/GoMuse-v{VERSION_NAME}.apk"))
    build_apk("app", sources, out)
    run([BT / "apksigner", "verify", "--verbose", out])
    run([BT / "zipalign", "-c", "-p", "4", out])
    r = run([BT / "aapt", "dump", "badging", out])
    print(r.stdout)

if __name__ == "__main__":
    main()
