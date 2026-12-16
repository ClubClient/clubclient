"""Two Fabric development clients on loopback. Run after the clubRuntimeData Gradle task."""
from pathlib import Path
import argparse
import json
import os
import shutil
import socket
import subprocess
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("world", type=Path)
parser.add_argument("output", type=Path)
options = parser.parse_args()
node = Path.cwd() / "versions/1.21.11"
runtime = json.loads((node / "build/qa-runtime.json").read_text(encoding="utf-8"))
base = options.output.resolve()
source = options.world.resolve()
if not (source / "level.dat").is_file() or source in base.parents:
    parser.error("Use a disposable 1.21.11 save and a separate, new output directory")
base.mkdir(parents=True, exist_ok=False)
host, guest = base / "host", base / "guest"
shutil.copytree(source, host / "saves/ClubPairLab")
(host / "pair.test").touch()
guest.mkdir()
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    port = str(sock.getsockname()[1])


def start(path, role, extra):
    (path / "options.txt").write_text(
        "lang:en_us\nguiScale:2\noverrideWidth:960\noverrideHeight:540\nmaxFps:60\nenableVsync:false\n"
        "renderDistance:5\nsimulationDistance:5\npauseOnLostFocus:false\nsoundCategory_master:0.0\n"
        "onboardAccessibility:false\ntutorialStep:none\n", encoding="utf-8")
    env = {k: v for k, v in os.environ.items() if not k.startswith("CLUB_")}
    env.update(CLUB_HARNESS="pair-" + role, CLUB_PAIR_PORT=port)
    cmd = ["java", "-Xmx1936m", *runtime["jvm"], runtime["main"], "--username", "Club" + role,
           "--uuid", "0" * 31 + ("1" if role == "host" else "2"), *extra]
    with (path / "client.log").open("wb") as stream:
        return subprocess.Popen(cmd, cwd=path, env=env, stdout=stream, stderr=subprocess.STDOUT,
                                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))


def wait_for(process, path, limit):
    end = time.monotonic() + limit
    while not path.exists() and process.poll() is None and time.monotonic() < end:
        time.sleep(.4)
    if not path.exists():
        raise RuntimeError(f"Missing {path}. See client.log in the corresponding instance.")


owner = start(host, "host", ["--quickPlaySingleplayer", "ClubPairLab"])
peer = None
try:
    wait_for(owner, host / "pair.ready", 150)
    peer = start(guest, "guest", ["--quickPlayMultiplayer", "127.0.0.1:" + port])
    wait_for(owner, host / "club-harness-report.txt", 185)
    (guest / "pair.done").touch()
    for process, path, checks in [(owner, host, 10), (peer, guest, 2)]:
        if process.wait(60):
            raise RuntimeError(f"Process failed in {path}")
        body = (path / "club-harness-report.txt").read_text(encoding="utf-8")
        print(body)
        if f"{checks} passed, 0 failed" not in body or "EXCEPTION" in body or "INVALID" in body:
            raise RuntimeError(f"Incomplete checks in {path}")
    if len(list((host / "screenshots").glob("club-*-pair-*.png"))) != 3:
        raise RuntimeError("Missing occlusion evidence")
finally:
    for process in (peer, owner):
        if process and process.poll() is None:
            process.terminate()
            process.wait(15)
