"""Report stable releases for direct, pinned dependencies. Python 3.11+, no writes."""
import concurrent.futures
import re
import tomllib
import urllib.request
from pathlib import Path
from xml.etree import ElementTree

ANDROID = Path(__file__).resolve().parents[2] / "android"
GOOGLE = "https://dl.google.com/dl/android/maven2"
CENTRAL = "https://repo.maven.apache.org/maven2"


def declared(build, catalog):
    result = {}
    aliases = {key.replace("-", "."): item for key, item in catalog["libraries"].items()}
    for key in re.findall(r"\blibs\.([\w.]+)", build):
        if key.startswith("plugins."):
            continue
        item = aliases[key.removesuffix(".get")]
        if "version" in item:
            result[item["module"]] = catalog["versions"][item["version"]["ref"]]
        elif not item["module"].startswith("androidx.compose"):
            raise ValueError(f"Unmanaged module {key}")
    for module, version in re.findall(r'"([\w.]+:[\w.-]+):([\d.]+)"', build):
        result[module] = version
    result["com.android.tools.build:gradle"] = catalog["versions"]["agp"]
    result["org.jetbrains.kotlin:compose-compiler-gradle-plugin"] = catalog["versions"]["kotlin"]
    result["com.google.devtools.ksp:symbol-processing-gradle-plugin"] = catalog["plugins"]["ksp"]["version"]
    return result


def numeric(value):
    return tuple(int(part) for part in value.split("."))


def stable(xml):
    versions = ElementTree.fromstring(xml).findall("./versioning/versions/version")
    return max((v.text for v in versions if re.fullmatch(r"\d+(?:\.\d+)+", v.text or "")), key=numeric)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def inspect(item):
    module, current = item
    registry = GOOGLE if module.startswith(("androidx.", "com.android.", "com.google.mlkit:")) else CENTRAL
    if module.startswith("cz.adaptech.tesseract4android:"):
        registry = "https://jitpack.io"
    group, artifact = module.split(":")
    path = group.replace(".", "/") + "/" + artifact
    url = f"{registry}/{path}/maven-metadata.xml"
    try:
        with urllib.request.build_opener(NoRedirect).open(url, timeout=15) as response:
            latest = stable(response.read(2_000_000))
        state = "обновление" if numeric(latest) > numeric(current) else "совпадает" if latest == current else "проверить вручную"
    except (OSError, ValueError, ElementTree.ParseError) as error:
        latest, state = "—", f"нет данных ({getattr(error, 'code', type(error).__name__)})"
    return f"| [{module}]({url}) | {current} | {latest} | {state} |"


if __name__ == "__main__":
    catalog = tomllib.loads((ANDROID / "gradle/libs.versions.toml").read_text(encoding="utf-8"))
    build = (ANDROID / "app/build.gradle.kts").read_text(encoding="utf-8")
    print("| Модуль | В проекте | Стабильная в реестре | Статус |\n|---|---|---|---|")
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        for line in pool.map(inspect, sorted(declared(build, catalog).items())):
            print(line)
