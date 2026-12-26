"""Stage one signed TKB channel and preserve the other on GitHub Pages."""
import hashlib
import html
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
from datetime import datetime, timezone
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

BASE = "https://ngocminhvn.github.io/tkb/"
FILES = ("TKB-SV.apk", "TKB-SV.apk.xz", "update.json")
CHANNELS = ("release", "dev")


def prefix(channel):
    return "dev/" if channel == "dev" else ""


def digest(path):
    with path.open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()


def certificate(path):
    tool = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0/apksigner"
    result = subprocess.check_output(
        [str(tool), "verify", "--print-certs", str(path)], text=True
    )
    return next(line.split(": ", 1)[1].strip().lower()
                for line in result.splitlines()
                if line.startswith("Signer #1 certificate SHA-256 digest: "))


def fetch(relative, target, optional=False):
    request = Request(BASE + relative + "?t=" + str(time.time_ns()),
                      headers={"Cache-Control": "no-cache", "User-Agent": "TKB-Publisher"})
    for attempt in range(3):
        try:
            with urlopen(request, timeout=90) as response, target.open("wb") as out:
                shutil.copyfileobj(response, out)
            return True
        except HTTPError as exc:
            if exc.code == 404 and optional:
                target.unlink(missing_ok=True)
                return False
            if attempt == 2:
                raise
        except (OSError, URLError):
            if attempt == 2:
                raise
        time.sleep(2 ** attempt)


def read_manifest(folder, channel):
    data = json.loads((folder / "update.json").read_text())
    url = BASE + prefix(channel)
    if (data["apkUrl"] != url + FILES[0] or data["packageUrl"] != url + FILES[1]
            or data["compression"] != "xz"
            or type(data["versionCode"]) is not int or data["versionCode"] <= 0):
        raise ValueError("Invalid channel manifest: " + channel)
    if channel == "dev" and not data["versionName"].endswith("dev"):
        raise ValueError("Invalid Dev version")
    if channel == "release" and data["versionName"].lower().endswith("dev"):
        raise ValueError("Dev version in Release")
    return data


def verify(folder, data, expected_cert):
    for filename, size, sha in ((FILES[0], "sizeBytes", "sha256"),
                                (FILES[1], "packageSizeBytes", "packageSha256")):
        path = folder / filename
        if path.stat().st_size != data[size] or digest(path) != data[sha].lower():
            raise ValueError("Published file mismatch: " + str(path))
    if certificate(folder / FILES[0]) != expected_cert:
        raise ValueError("Signing certificate mismatch")


def changelog(channel, version):
    if channel == "release":
        notes = Path("CHANGELOG.md").read_text(encoding="utf-8")
        for section in notes.split("\n## ")[1:]:
            title, _, body = section.partition("\n")
            if title.strip() == version and body.strip():
                return body.strip()
    return subprocess.check_output(["git", "log", "-1", "--pretty=%s"], text=True).strip()


def main():
    channel = os.environ["TKB_CHANNEL"]
    if channel not in CHANNELS:
        raise ValueError("Unknown channel")
    run = int(os.environ["GITHUB_RUN_NUMBER"])
    version = f"1.0.{run}" + ("R" if channel == "release" else "dev")
    apk = Path("app/build/outputs/apk/release/app-release.apk")
    expected_cert = certificate(apk)
    pages = Path("pages")
    pages.mkdir(exist_ok=True)
    manifests = {}
    for name in CHANNELS:
        folder = pages / prefix(name)
        folder.mkdir(parents=True, exist_ok=True)
        if not fetch(prefix(name) + "update.json", folder / "update.json", optional=True):
            continue
        data = read_manifest(folder, name)
        if name == channel:
            if data["versionCode"] >= 100000 + run:
                raise ValueError("Refusing to replace a newer or equal published version")
            continue
        for filename in FILES[:2]:
            fetch(prefix(name) + filename, folder / filename)
        verify(folder, data, expected_cert)
        manifests[name] = data

    folder = pages / prefix(channel)
    shutil.copyfile(apk, folder / FILES[0])
    with (folder / FILES[1]).open("wb") as output:
        subprocess.run(["xz", "-9", "-c", str(apk)], stdout=output, check=True)
    url = BASE + prefix(channel)
    data = {
        "versionCode": 100000 + run, "versionName": version,
        "apkUrl": url + FILES[0], "packageUrl": url + FILES[1],
        "compression": "xz", "sha256": digest(folder / FILES[0]),
        "packageSha256": digest(folder / FILES[1]),
        "sizeBytes": (folder / FILES[0]).stat().st_size,
        "packageSizeBytes": (folder / FILES[1]).stat().st_size,
        "changelog": changelog(channel, version),
        "commit": os.environ["GITHUB_SHA"],
        "publishedAt": datetime.now(timezone.utc).isoformat(),
    }
    (folder / "update.json").write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n")
    verify(folder, data, expected_cert)
    manifests[channel] = data
    (pages / ".nojekyll").touch()
    links = []
    for name in CHANNELS:
        if name in manifests:
            label = html.escape(manifests[name]["versionName"])
            links.append(f'<p><a href="{prefix(name)}TKB-SV.apk">{name.title()} — {label}</a></p>')
        else:
            links.append(f"<p>{name.title()}: Chưa phát hành</p>")
    (pages / "index.html").write_text(
        '<!doctype html><html lang="vi"><meta charset="utf-8">'
        '<meta name="viewport" content="width=device-width,initial-scale=1">'
        '<title>TKB SV — Tải APK</title><h1>TKB SV</h1>' + "".join(links) + "</html>",
        encoding="utf-8",
    )
    out = Path("output")
    out.mkdir(exist_ok=True)
    shutil.copyfile(apk, out / f"TKB-SV-{version}.apk")
    print(json.dumps(data, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
