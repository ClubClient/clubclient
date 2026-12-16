"""Validate the contents of the distributable JARs produced by the Gradle build."""
from hashlib import sha256
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def properties(path):
    pairs = (line.split("=", 1) for line in path.read_text("utf8").splitlines()
             if "=" in line and not line.lstrip().startswith("#"))
    return {key.strip(): value.strip() for key, value in pairs}


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def verify(node, version):
    config = properties(node / "gradle.properties")
    mc = config["minecraft_version"]
    require(mc == node.name, f"Unexpected Minecraft version under {node}")
    expected = f"{version}+mc{mc}"
    folder = node / "build/libs"
    jar = folder / f"club-{expected}.jar"
    require(list(folder.glob("club-*.jar")) == [jar], f"Expected exactly {jar}")
    with zipfile.ZipFile(jar) as archive:
        entries = set(archive.namelist())
        require(archive.testzip() is None and len(entries) == len(archive.namelist()), f"Corrupt or duplicate entries in {jar}")
        require(not any(name.startswith("com/club/harness/") for name in entries), f"Test code in {jar}")
        for name in ("OFL_club", "LICENSE_club"):
            require(len(archive.read(name)) > 500, f"Missing or incomplete {name} in {jar}")
        meta = json.loads(archive.read("fabric.mod.json"))
        require(meta["id"] == "club" and meta["version"] == expected, f"Incorrect version in {jar}")
        require(meta["environment"] == "client" and "fabric-api" in meta["depends"], f"Incorrect dependencies in {jar}")
        require(meta["depends"]["minecraft"] == config["minecraft_range"], f"Incorrect Minecraft range in {jar}")
        require(meta["icon"] in entries and "club.mixins.json" in meta["mixins"], f"Missing resources in {jar}")
        mixins = json.loads(archive.read("club.mixins.json"))
        classes = [mixins["package"] + "." + cls for cls in mixins["client"]]
        classes += [mixins["plugin"], *meta["entrypoints"]["main"], *meta["entrypoints"]["client"]]
        for cls in classes:
            require(cls.replace(".", "/") + ".class" in entries, f"Missing {cls} in {jar}")
        languages = [json.loads(archive.read(f"assets/club/lang/{lang}.json")) for lang in ("en_us", "ru_ru")]
        require(languages[0].keys() == languages[1].keys(), f"Language keys differ in {jar}")
        require("club.ui.wear_alert" in languages[0], f"Incomplete translations in {jar}")
    return f"{sha256(jar.read_bytes()).hexdigest()}  {jar.name}"


def main():
    version = properties(ROOT / "gradle.properties")["mod_version"]
    nodes = sorted(path.parent for path in (ROOT / "versions").glob("*/gradle.properties"))
    require(nodes, "No Minecraft versions found")
    manifest = "\n".join(verify(node, version) for node in nodes) + "\n"
    target = ROOT / "build" / "club-SHA256SUMS.txt"
    target.parent.mkdir(exist_ok=True)
    target.write_text(manifest, encoding="utf8", newline="\n")
    print(manifest, end="")


if __name__ == "__main__":
    main()
