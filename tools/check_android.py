"""Compile the optional Android backend, then compare its example scenes with a local JDK."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import time
from tempfile import TemporaryDirectory
import zipfile

from check import ROOT, jdk_tool

PACKAGE = "org.scoreengraver.probe"
DESKTOP_ONLY = {"Main.java", "Pdf.java", "PdfDrawing.java", "PdfText.java"}


def run(*command, capture=False):
    return subprocess.run(command, cwd=ROOT, check=True, stdout=subprocess.PIPE if capture else None).stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--font", type=Path, required=True)
    parser.add_argument("--port", type=int, required=True, help="ADB server port of an isolated test emulator")
    parser.add_argument("--serial", required=True, help="ADB serial of that test emulator")
    parser.add_argument("--out", type=Path, default=ROOT / "build" / "android-check")
    args = parser.parse_args()
    sdk, output = args.sdk.resolve(), args.out.resolve()
    suffix = ".exe" if os.name == "nt" else ""
    script = ".bat" if os.name == "nt" else ""
    tools = sorted((sdk / "build-tools").iterdir(), key=lambda p: tuple(int(x) for x in p.name.split(".") if x.isdigit()))[-1]
    android = sdk / "platforms" / "android-35" / "android.jar"
    adb = (sdk / "platform-tools" / ("adb" + suffix), "-P", str(args.port), "-s", args.serial)
    api = int(run(*adb, "shell", "getprop", "ro.build.version.sdk", capture=True))
    if api < 26:
        raise SystemExit("This smoke suite requires Android API 26 or newer")
    sources = sorted(p for p in (ROOT / "src").rglob("*.java") if p.name not in DESKTOP_ONLY)
    adapter = sorted((ROOT / "android" / "src").rglob("*.java"))
    tests = sorted((ROOT / "android" / "test").rglob("*.java"))
    samples = sorted(p for p in (ROOT / "examples").iterdir() if p.suffix in {".musicxml", ".mscx"})
    output.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix="build-", dir=output) as temporary:
        work = Path(temporary)
        check(args, output, work, tools, android, adb, suffix, script, sources, adapter, tests, samples)


def check(args, output, work, tools, android, adb, suffix, script, sources, adapter, tests, samples):
    classes, dex, assets = (work / part for part in ("classes", "dex", "assets"))
    for directory in (classes, dex, assets / "scores"):
        directory.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(args.font, assets / "Bravura.otf")
    for sample in samples:
        shutil.copyfile(sample, assets / "scores" / sample.name)
    # Exercise both archive readers without adding generated binaries to the source tree.
    for original, filename, member in (("bends.mscx", "native-archive.mscz", "score.mscx"),
                                       ("tempo.musicxml", "xml-archive.mxl", "score.musicxml")):
        with zipfile.ZipFile(assets / "scores" / filename, "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("META-INF/container.xml", f'<container><rootfiles><rootfile full-path="{member}"/></rootfiles></container>')
            archive.write(ROOT / "examples" / original, member)
            if filename.endswith(".mscz"):
                archive.writestr("score_style.mss", '<museScore version="4.70"><Style><spatium>1.75</spatium></Style></museScore>')
    samples = sorted((assets / "scores").iterdir())
    run(jdk_tool("javac"), "--release", "17", "-encoding", "UTF-8", "-Xlint:all", "-Werror",
        "-classpath", android, "-d", classes, *sources, *adapter, *tests)
    expected = run(jdk_tool("java"), "-cp", classes, "org.scoreengraver.SmokeScenes", *samples, capture=True)
    core = work / "core.jar"
    run(jdk_tool("jar"), "--create", "--file", core, "-C", classes, ".")
    run(tools / ("d8" + script), "--min-api", "26", "--lib", android, "--output", dex, core)
    unsigned, apk = work / "unsigned.apk", work / "probe.apk"
    run(tools / ("aapt2" + suffix), "link", "--manifest", ROOT / "android" / "test" / "AndroidManifest.xml",
        "-I", android, "-o", unsigned)
    with zipfile.ZipFile(unsigned, "a") as archive:
        for item in dex.glob("*.dex"):
            archive.write(item, item.name)
        for item in assets.rglob("*"):
            if item.is_file():
                archive.write(item, "assets/" + item.relative_to(assets).as_posix())
    key = output / "test.jks"
    if not key.exists():
        run(jdk_tool("keytool"), "-genkeypair", "-keystore", key, "-storepass", "engraver-test", "-keypass", "engraver-test",
            "-alias", "probe", "-keyalg", "RSA", "-keysize", "2048", "-validity", "30", "-dname", "CN=Local engraving test", "-noprompt")
    run(tools / ("apksigner" + script), "sign", "--ks", key, "--ks-pass", "pass:engraver-test",
        "--key-pass", "pass:engraver-test", "--out", apk, unsigned)
    run(*adb, "install", "-r", apk)
    run(*adb, "shell", "am", "force-stop", PACKAGE)
    run(*adb, "shell", "am", "start", "-W", "-n", PACKAGE + "/org.scoreengraver.AndroidSmoke")
    pid = run(*adb, "shell", "pidof", PACKAGE, capture=True).decode().strip()
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        log = run(*adb, "logcat", "-d", "--pid", pid, "-s", "ScoreEngraverProbe:I", capture=True).decode()
        if "ScoreEngraverProbe: FAIL" in log:
            raise SystemExit(log)
        if "ScoreEngraverProbe: PASS" in log:
            break
        time.sleep(2)
    else:
        raise SystemExit("Android smoke test did not finish")
    actual = run(*adb, "exec-out", "run-as", PACKAGE, "cat", "files/fingerprints.txt", capture=True)
    (output / "desktop.txt").write_bytes(expected)
    (output / "android.txt").write_bytes(actual)
    if sorted(actual.splitlines()) != sorted(expected.splitlines()):
        differences = set(actual.splitlines()) ^ set(expected.splitlines())
        raise SystemExit("Scene fingerprints differ:\n" + "\n".join(line.decode() for line in sorted(differences)))
    rendered = output / "rendered"
    rendered.mkdir(exist_ok=True)
    for sample in samples:
        for extension in (".pdf", ".png"):
            name = sample.name + extension
            (rendered / name).write_bytes(run(*adb, "exec-out", "run-as", PACKAGE, "cat", "files/rendered/" + name, capture=True))
    print(f"{len(samples)}/{len(samples)} score fixtures: identical Android/JDK scenes, native PDF and Canvas passed")


if __name__ == "__main__":
    main()
