#!/usr/bin/env python3
"""Download and validate the 19 bundled extension APKs into app/src/main/assets/bundled_extensions."""

import json
import pathlib
import sys
import time
import urllib.error
import urllib.request
import zipfile


ROOT_DIR = pathlib.Path(__file__).resolve().parent.parent
MANIFEST_PATH = ROOT_DIR / "scripts" / "bundled_extensions.json"
ASSETS_DIR = ROOT_DIR / "app" / "src" / "main" / "assets" / "bundled_extensions"
USER_AGENT = "Mihon-Kotatsu-Bundler/1.0"
REQUIRED_LIB_VERSION = "1.6"


def download_bytes(url: str, max_attempts: int = 4) -> bytes:
    last_error = None
    for attempt in range(1, max_attempts + 1):
        req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                if resp.status != 200:
                    raise RuntimeError(f"HTTP {resp.status} for {url}")
                return resp.read()
        except (urllib.error.URLError, TimeoutError, RuntimeError) as exc:
            last_error = exc
            if attempt < max_attempts:
                sleep_s = 2 ** attempt
                print(
                    f"  Retry {attempt}/{max_attempts - 1} for {url} after error: {exc} (sleeping {sleep_s}s)",
                    file=sys.stderr,
                )
                time.sleep(sleep_s)
    raise RuntimeError(f"Failed to download {url} after {max_attempts} attempts: {last_error}")


def validate_apk(path: pathlib.Path) -> None:
    size = path.stat().st_size
    if size <= 10_000:
        raise RuntimeError(f"{path.name} is too small ({size} bytes)")
    with zipfile.ZipFile(path, "r") as zf:
        names = set(zf.namelist())
        if "AndroidManifest.xml" not in names:
            raise RuntimeError(f"{path.name} is missing AndroidManifest.xml")
        if not any(name == "classes.dex" or (name.startswith("classes") and name.endswith(".dex")) for name in names):
            raise RuntimeError(f"{path.name} has no classes*.dex")


def main() -> int:
    if not MANIFEST_PATH.is_file():
        print(f"Missing manifest: {MANIFEST_PATH}", file=sys.stderr)
        return 1

    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    ASSETS_DIR.mkdir(parents=True, exist_ok=True)

    target_filenames = set()
    for store in manifest["stores"]:
        for pkg in store["packages"]:
            target_filenames.add(f"{pkg['packageName']}.ext")

    for existing in ASSETS_DIR.glob("*.ext"):
        if existing.name not in target_filenames:
            existing.unlink()

    downloaded = []
    total_bytes = 0

    for store in manifest["stores"]:
        store_name = store["name"]
        index_url = store["indexJsonUrl"]
        print(f"Fetching index for {store_name}: {index_url}")
        raw_index = download_bytes(index_url)
        index_data = json.loads(raw_index.decode("utf-8"))

        ext_list = index_data.get("extensionList", {}).get("extensions", [])
        by_pkg = {item["packageName"]: item for item in ext_list if "packageName" in item}

        for pkg in store["packages"]:
            pkg_name = pkg["packageName"]
            label = pkg["label"]
            entry = by_pkg.get(pkg_name)
            if entry is None:
                raise RuntimeError(f"Package {pkg_name} ({label}) not found in {store_name} index")

            lib_version = str(entry.get("extensionLib", ""))
            if lib_version != REQUIRED_LIB_VERSION:
                raise RuntimeError(
                    f"Package {pkg_name} has extensionLib={lib_version!r}, expected {REQUIRED_LIB_VERSION!r}",
                )

            apk_url = entry.get("resources", {}).get("apkUrl")
            if not apk_url:
                raise RuntimeError(f"Package {pkg_name} is missing resources.apkUrl")

            apk_bytes = download_bytes(apk_url)
            dest = ASSETS_DIR / f"{pkg_name}.ext"
            staged = ASSETS_DIR / f"{pkg_name}.ext.part"
            staged.write_bytes(apk_bytes)
            try:
                validate_apk(staged)
                staged.replace(dest)
            finally:
                if staged.exists():
                    staged.unlink()

            size = dest.stat().st_size
            total_bytes += size
            downloaded.append((store_name, label, pkg_name, entry.get("versionName", "?"), size))
            print(f"  [OK] {pkg_name} ({label} v{entry.get('versionName', '?')}) -> {size / 1024:.1f} KiB")

    print(
        f"\nSuccessfully bundled {len(downloaded)}/{len(target_filenames)} extensions "
        f"({total_bytes / (1024 * 1024):.2f} MiB) into {ASSETS_DIR}",
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
