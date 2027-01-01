"""Validate the contents of the distributable JARs produced by the Gradle build."""
from hashlib import sha256
import json
from pathlib import Path
from struct import unpack
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def properties(path):
    pairs = (line.split("=", 1) for line in path.read_text("utf8").splitlines()
             if "=" in line and not line.lstrip().startswith("#"))
    return {key.strip(): value.strip() for key, value in pairs}


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def verify_ui(archive, mc):
    assets = "assets/club/"
    fonts = assets + "ui/font/msdf/"
    require(b"SIL OPEN FONT LICENSE" in archive.read(fonts + "clover-OFL.txt").upper(),
            "Missing Clover font licence")
    for face in ("clover", "clover-medium"):
        atlas = json.loads(archive.read(fonts + face + ".json"))
        image = archive.read(fonts + face + ".png")
        require(image.startswith(b"\x89PNG\r\n\x1a\n") and unpack(">II", image[16:24]) ==
                (atlas["atlas"]["width"], atlas["atlas"]["height"]), f"Invalid {face} atlas size")
        glyphs = {glyph["unicode"] for glyph in atlas["glyphs"]}
        required = "0123456789:%FPS" + "Ёё" + "".join(map(chr, range(0x410, 0x450)))
        require(set(map(ord, required)) <= glyphs, f"Missing {face} HUD or Cyrillic glyphs")

    shaders = assets + ("immediate/" if mc in {"1.16.5","1.20.1","1.21.4","1.21.5"} else "shaders/")
    core = shaders + "core/"
    require(b"Sampler0" in archive.read(shaders + "include/club_glass.glsl"), "Missing glass sampler")
    legacy = mc in {"1.16.5","1.20.1","1.21","1.21.1","1.21.4","1.21.5"}
    if legacy:
        program = json.loads(archive.read(core + "ui_glass.json"))
        require({"name": "Sampler0"} in program["samplers"], "Glass program lacks Sampler0")
        fragment = "ui_glass"
        renderer = "ModernBackend"
    else:
        fragment = "club_ui_glass330" if mc == "1.21.11" else "club_ui_glass"
        renderer = "ModernShapes"
    require(b"<club:club_glass.glsl>" in archive.read(core + fragment + ".fsh"),
            f"Missing glass filter for {mc}")
    for name in ("GlassBackdrop", renderer):
        require("com/club/ui/backend/" + name + ".class" in archive.namelist(),
                f"Missing {name} renderer for {mc}")


def verify(node, version):
    config = properties(node / "gradle.properties")
    mc = config["minecraft_version"]
    require(mc == node.name, f"Unexpected Minecraft version under {node}")
    expected = f"{version}+mc{mc}"+(".r2" if mc=="1.21.1" else "")
    folder = node / "build/libs"
    jar = folder / f"club-{expected}.jar"
    require(list(folder.glob("club-*.jar")) == [jar], f"Expected exactly {jar}")
    with zipfile.ZipFile(jar) as archive:
        entries = set(archive.namelist())
        require(archive.testzip() is None and len(entries) == len(archive.namelist()), f"Corrupt or duplicate entries in {jar}")
        require(not any(name.startswith("com/club/harness/") for name in entries), f"Test code in {jar}")
        retired = ("com/club/modules/hands/", "com/club/config/ClubConfig$Hand",
                   "com/club/modules/animations/", "com/club/config/ClubConfig$Animations",
                   "com/club/ui/menu/MenuAnimations", "com/club/ui/menu/SwingPreview",
                   "com/club/mixin/MixinLivingEntity.class", "assets/club/ui/swing-snow.png")
        stale = sorted(name for name in entries if name.startswith(retired))
        require(not stale, f"Retired first-person code or assets in {jar}: {stale}")
        for name in ("menu-symbols", "menu-header", "menu-ornaments", "constellation", "crescent"):
            image = "assets/club/ui/" + name + ".png"
            data = archive.read(image)
            require(data.startswith(b"\x89PNG\r\n\x1a\n"), "Invalid artwork " + name)
            if name in ("menu-symbols", "constellation", "crescent"):
                expected_size = (768, 384) if name == "menu-symbols" else (1560, 160)
                size = tuple(int.from_bytes(data[i:i+4], "big") for i in (16, 20))
                require(size == expected_size, "Wrong texture size " + name)
                require(json.loads(archive.read(image + ".mcmeta"))["texture"]["blur"], "No filtering " + name)
        for name in ("OFL_club", "LICENSE_club"):
            require(len(archive.read(name)) > 500, f"Missing or incomplete {name} in {jar}")
        meta = json.loads(archive.read("fabric.mod.json"))
        require(meta["id"] == "club" and meta["version"] == expected, f"Incorrect version in {jar}")
        require(meta["environment"] == "client" and ("fabric" if mc=="1.16.5" else "fabric-api") in meta["depends"], f"Incorrect dependencies in {jar}")
        require(meta["depends"]["java"] == ">=21" and meta["depends"]["minecraft"] == config["minecraft_range"] and config["minecraft_range"] == (">=1.21.1 <1.21.2" if mc=="1.21.1" else "="+mc), f"Incorrect Minecraft range in {jar}")
        require(meta["icon"] in entries and "club.mixins.json" in meta["mixins"], f"Missing resources in {jar}")
        mixins = json.loads(archive.read("club.mixins.json"))
        classes = [mixins["package"] + "." + cls for cls in mixins["client"]]
        classes += [mixins["plugin"], *meta["entrypoints"]["main"], *meta["entrypoints"]["client"]]
        for cls in classes:
            require(cls.replace(".", "/") + ".class" in entries, f"Missing {cls} in {jar}")
        languages = [json.loads(archive.read(f"assets/club/lang/{lang}.json")) for lang in ("en_us", "ru_ru")]
        require(languages[0].keys() == languages[1].keys(), f"Language keys differ in {jar}")
        require("club.ui.wear_alert" in languages[0], f"Incomplete translations in {jar}")
        require(not {"club.ui.hands", "club.ui.animations", "club.ui.swing_preview", "club.ui.amplitude"} & languages[0].keys(),
                f"Obsolete first-person settings in {jar}")
        verify_ui(archive, mc)
    return f"{sha256(jar.read_bytes()).hexdigest()}  {jar.name}"


def main():
    version = properties(ROOT / "gradle.properties")["mod_version"]
    nodes = [ROOT / "versions" / v for v in ("1.16.5","1.20.1","1.21","1.21.1","1.21.4","1.21.5")]
    require(nodes, "No Minecraft versions found")
    manifest = "\n".join(verify(node, version) for node in nodes) + "\n"
    target = ROOT / "build" / "club-SHA256SUMS.txt"
    target.parent.mkdir(exist_ok=True)
    target.write_text(manifest, encoding="utf8", newline="\n")
    print(manifest, end="")


if __name__ == "__main__":
    main()
