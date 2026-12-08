"""Runs ktfmt on the files given as arguments, downloading the pinned ktfmt jar from Maven Central on first use.

Usage: python ktfmt.py [ktfmt options] <files>

The jar is cached in the user's cache directory (KTFMT_CACHE_DIR overrides it) and checked against the SHA-256
checksum that Maven Central publishes next to it. Running it needs Java 17 or newer on the PATH or in JAVA_HOME.
"""

import hashlib
import http.client
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

# renovate: datasource=maven depName=com.facebook:ktfmt
KTFMT_VERSION = "0.64"

JAR_URL = (
    f"https://repo1.maven.org/maven2/com/facebook/ktfmt/{KTFMT_VERSION}/ktfmt-{KTFMT_VERSION}-with-dependencies.jar"
)


def cache_dir() -> Path:
    override = os.environ.get("KTFMT_CACHE_DIR")
    if override:
        return Path(override)
    if sys.platform == "win32":
        base = Path(os.environ.get("LOCALAPPDATA", Path.home() / "AppData" / "Local"))
    elif sys.platform == "darwin":
        base = Path.home() / "Library" / "Caches"
    else:
        base = Path(os.environ.get("XDG_CACHE_HOME", Path.home() / ".cache"))
    return base / "ktfmt"


def download(url: str) -> bytes:
    try:
        with urllib.request.urlopen(url, timeout=120) as response:
            return response.read()
    except (OSError, http.client.HTTPException) as e:
        sys.exit(f"Could not download {url}: {e}")


def ktfmt_jar() -> Path:
    jar = cache_dir() / f"ktfmt-{KTFMT_VERSION}-with-dependencies.jar"
    if jar.is_file():
        return jar

    print(f"Downloading {JAR_URL}", file=sys.stderr)
    content = download(JAR_URL)
    expected = download(JAR_URL + ".sha256").decode("ascii").split()[0].lower()
    actual = hashlib.sha256(content).hexdigest()
    if actual != expected:
        sys.exit(f"Checksum mismatch for {JAR_URL}: expected {expected}, got {actual}")

    jar.parent.mkdir(parents=True, exist_ok=True)
    # Write to a temporary file and rename it, so a concurrent run never sees a partial jar.
    fd, tmp = tempfile.mkstemp(dir=jar.parent, suffix=".tmp")
    try:
        with os.fdopen(fd, "wb") as out:
            out.write(content)
        os.replace(tmp, jar)
    except BaseException:
        Path(tmp).unlink(missing_ok=True)
        # On Windows, the rename fails while a concurrent run uses the jar it has just downloaded.
        if not jar.is_file():
            raise
    return jar


def java_executable() -> str:
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / ("java.exe" if sys.platform == "win32" else "java")
        if candidate.is_file():
            return str(candidate)
    java = shutil.which("java")
    if java is None:
        sys.exit("ktfmt needs Java 17 or newer: put java on the PATH or set JAVA_HOME")
    return java


def main() -> int:
    return subprocess.call([java_executable(), "-jar", str(ktfmt_jar()), *sys.argv[1:]])


if __name__ == "__main__":
    sys.exit(main())
