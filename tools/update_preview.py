"""Update the locally signed PR 14 preview. Never uninstall or clear app data."""
import argparse
import fcntl
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

PACKAGE = "at.cip.galleryshare.debug.pr14"
STATE = Path.home() / ".local/share/gallery-share/preview"
KEY = STATE / "preview.keystore"
COUNTER = STATE / "version"
ROOT = Path(__file__).resolve().parents[1]
LIMIT = 2_100_000_000


def output(*args):
    return subprocess.check_output(args, text=True).strip()


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def reserve(counter, installed):
    with (counter.parent / "lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        value = counter.read_text().strip()
        require(re.fullmatch(r"[1-9][0-9]{0,9}", value), "Invalid version counter")
        code = max(int(value), installed) + 1
        require(code <= LIMIT, "Version counter exhausted")
        with tempfile.NamedTemporaryFile(dir=counter.parent, mode="w", delete=False) as tmp:
            tmp.write(str(code))
            tmp.flush()
            os.fsync(tmp.fileno())
        os.replace(tmp.name, counter)
        return code


def identity(apk):
    signer = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0/lib/apksigner.jar"
    certs = output("java", "-jar", signer, "verify", "--print-certs", apk)
    fingerprints = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", certs, re.M)
    require(len(fingerprints) == 1, "Expected one APK signer")
    match = re.match(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",
                     output("aapt2", "dump", "badging", apk))
    require(match and match[1] == PACKAGE, "Unexpected package")
    return fingerprints[0], int(match[2]), match[3]


def update(serial, initialize, directory):
    def adb(*args):
        return output("adb", "-s", serial, *args)

    def installed():
        path = adb("shell", "pm", "path", "--user", "0", PACKAGE)
        require(path.startswith("package:/") and "\n" not in path, "Expected one installed preview APK")
        apk = directory / "installed.apk"
        adb("pull", path[len("package:"):], apk)
        return identity(apk)

    def snapshot():
        result = adb("shell", "run-as", PACKAGE, "sha256sum", "shared_prefs/connection_v1.xml")
        require(re.match(r"^[0-9a-f]{64} ", result), "Cannot verify saved settings")
        return result.split()[0]

    original = installed()
    fingerprint, current, _ = original
    before = snapshot()
    source = Path.home() / ".android/debug.keystore" if initialize else KEY
    require(source.is_file(), "Missing signing key; restore private state before continuing")
    certificate = subprocess.check_output(["keytool", "-exportcert", "-keystore", source,
                                           "-alias", "androiddebugkey", "-storepass", "android"])
    require(hashlib.sha256(certificate).hexdigest() == fingerprint, "Installed signer mismatch")
    if initialize:
        require(current == 1 and not KEY.exists() and not COUNTER.exists(), "Already initialized or upgraded")
        with KEY.open("xb") as target:
            target.write(source.read_bytes())
        with COUNTER.open("x") as counter:
            counter.write("1")
    code = reserve(COUNTER, current)
    command = [os.environ.get("GRADLE", "gradle"), f"-PgalleryPreviewKey={KEY}",
               f"-PgalleryPreviewCode={code}", "-Pkotlin.compiler.execution.strategy=in-process", "--max-workers=2",
               ":app:testDebugUnitTest", ":app:lintDebug", ":app:assembleDebug", ":app:assembleDebugAndroidTest"]
    if shutil.which("aapt2"):
        command.append(f"-Pandroid.aapt2FromMavenOverride={shutil.which('aapt2')}")
    subprocess.run(command, check=True)
    apk = directory / "preview.apk"
    shutil.copyfile(ROOT / "app/build/outputs/apk/debug/app-debug.apk", apk)
    candidate = identity(apk)
    test_apk = directory / "test.apk"
    shutil.copyfile(ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk", test_apk)
    require(candidate[:2] == (fingerprint, code) and candidate[2].endswith("-preview"),
            "Built APK failed identity checks")
    require(installed() == original and snapshot() == before, "App or settings changed during build")
    require("Success" in adb("install", "-r", apk), "Update failed")
    require(installed() == candidate and snapshot() == before, "Post-update verification failed")
    require("Success" in adb("install", "-r", "-t", test_apk), "Updated; test APK install failed")
    result = adb("shell", "am", "instrument", "-w", "-e", "class",
                 "at.cip.galleryshare.PreviewUpgradeTest",
                 PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner")
    require("OK (1 test)" in result and snapshot() == before, "Updated; settings verification failed")
    print(f"{PACKAGE} {candidate[2]} ({code}): updated; encrypted settings unchanged and readable")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--initialize", action="store_true")
    args = parser.parse_args()
    require(re.fullmatch(r"127\.0\.0\.1:\d+", args.serial), "Use the local Wireless Debugging serial")
    os.chdir(ROOT)
    os.umask(0o077)
    STATE.mkdir(parents=True, exist_ok=True, mode=0o700)
    with (STATE / "update.lock").open("a") as lock, tempfile.TemporaryDirectory() as tmp:
        fcntl.flock(lock, fcntl.LOCK_EX)
        update(args.serial, args.initialize, Path(tmp))
