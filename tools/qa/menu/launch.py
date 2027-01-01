"""Launch the actual release JAR with production Fabric in a new disposable directory.

Run after: gradlew -I tools/qa/runtime.gradle clubRuntimeData build
This checks a production namespace. Loom's runClient would load the development classes instead.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import zipfile


def unique(paths):
    result, = paths
    return result


def launch(root, version, world, dest):
    node = root / 'versions' / version
    env = os.environ.copy()
    for flag in tuple(env):
        if flag.startswith('CLUB_'):
            del env[flag]
    home = Path(env.get('GRADLE_USER_HOME', Path.home() / '.gradle'))
    cache = home / 'caches' / 'fabric-loom' / version
    runtime = json.loads((node / 'build/qa-runtime.json').read_text(encoding='utf-8'))
    gradle = home / 'caches/modules-2/files-2.1'
    props = dict(line.split('=', 1) for line in (node/'gradle.properties').read_text(encoding='utf-8').splitlines()
                 if '=' in line and not line.startswith('#'))
    api_ver = props['fabric_api_version']
    api = unique((gradle / 'net.fabricmc.fabric-api/fabric-api' / api_ver).glob(f'*/fabric-api-{api_ver}.jar'))
    if version=='1.16.5':
        # The Maven artifact for this release contains only metadata. Use the complete release on Modrinth.
        api = root / 'build' / api.name
        if not api.exists() or hashlib.sha512(api.read_bytes()).hexdigest() != '20defa796ea605fbad3285a7216c3bf8ac88bffbd0eee997c77e49dd6fbcf86631ef4ab75ab571d3d402181d1aa5c2bd945985a5119b411ef014b31c4ee1a5fb':
            raise ValueError('Place Fabric API release IQ3UGSc2 from Modrinth in build/')
    suffix='.r2' if version=='1.21.1' else ''
    jar = unique((node/'build/libs').glob(f'club-*+mc{version}{suffix}.jar'))
    if not (world/'level.dat').is_file() or world in dest.parents:
        raise ValueError('Provide a disposable world for the matching version')
    dest.mkdir(parents=True, exist_ok=False)
    mods = dest/'mods'
    mods.mkdir()
    shutil.copyfile(jar, mods/jar.name)
    shutil.copyfile(api, mods/api.name)
    shutil.copytree(world, dest/'saves/ClubSmoke')
    (dest/'options.txt').write_text('lang:en_us\nguiScale:2\noverrideWidth:960\noverrideHeight:540\n'
            'maxFps:60\nrenderDistance:5\nsimulationDistance:5\npauseOnLostFocus:false\n'
            'soundCategory_master:0.03\nonboardAccessibility:false\ntutorialStep:none\n', encoding='utf-8')
    if os.getenv("QA_MODE")=="restart":
        source=dest.parent/os.environ["QA_FROM"]/'config/club_settings.json'
        (dest/'config').mkdir()
        shutil.copyfile(source,dest/'config/club_settings.json')
    options=dest/'options.txt'
    options.write_text(options.read_text().replace('en_us',os.getenv('QA_LANG','ru_ru')).replace('960',os.getenv('QA_W','1366')).replace('540',os.getenv('QA_H','768')).replace('guiScale:2','guiScale:'+os.getenv('QA_SCALE','2'))+'skipMultiplayerWarning:true\n',encoding='utf-8')
    cp = [Path(f) for f in runtime['cp'] if 'remapped_mods' not in f and Path(f).suffix == '.jar'
          and not Path(f).name.startswith(('minecraft-merged', 'mappings.', 'dev-launch-injector', 'fabric-log4j-util'))]
    if version=='1.16.5':
        cp=[f for f in cp if not f.name.startswith('joml-')]
    loader = unique(p for p in cp if p.name.startswith('fabric-loader-'))
    classes = dest/'classes'
    subprocess.run(['javac', '-encoding','UTF-8','-proc:none', '--release', '21', '-cp', str(loader), '-d', str(classes),
                    str(Path(__file__).with_name('ReleaseProbe.java'))], check=True, env=env)
    with zipfile.ZipFile(mods/'release-probe.jar','x') as out:
        out.writestr('fabric.mod.json', json.dumps({'schemaVersion':1, 'id':'club_release_probe', 'version':'1.0.0',
                      'environment':'client', 'entrypoints':{'client':['club.qa.ReleaseProbe']}}))
        for c in classes.rglob('*.class'):
            out.write(c,c.relative_to(classes))
    with zipfile.ZipFile(dest/'intermediary.jar','x') as out:
        out.write(cache/'intermediary-v2.tiny','mappings/mappings.tiny')
    cp.extend([cache/'minecraft-client.jar', dest/'intermediary.jar'])
    config = next(s.split('=',1)[1] for s in runtime['jvm'] if s.startswith('-Dfabric.dli.config='))
    args = [s.strip() for s in Path(config).read_text(encoding='utf-8').splitlines()]
    classpath = os.pathsep.join(str(p).replace('\\','/') for p in cp)
    (dest/'classpath.args').write_text('-classpath\n"'+classpath+'"\n',encoding='utf-8')
    cmd = ['java','-Xmx1152m','-XX:ActiveProcessorCount=4','-Dfabric.noGui=true','-Dfabric.development=false','-Dqa.game='+version,'-Dqa.jar='+jar.name,'-Dqa.mode='+os.getenv('QA_MODE','screens'),'@classpath.args',
           'net.fabricmc.loader.impl.launch.knot.KnotClient','--username','ClubSmoke',
           '--accessToken','local-test','--version',version,'--assetIndex',env.get('QA_INDEX', args[args.index('--assetIndex')+1]),
           '--assetsDir',args[args.index('--assetsDir')+1],'--quickPlaySingleplayer','ClubSmoke']
    if version=='1.16.5':
        cmd=cmd[:-2]
        cmd[1:1]=['-D'+s for s in args if s.startswith(('java.library.path=', 'org.lwjgl.librarypath='))]
    with (dest/'run.log').open('wb') as log:
        subprocess.run(cmd, cwd=dest, env=env, stdout=log, stderr=subprocess.STDOUT, check=True, timeout=315,
                       creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
    result = (dest/'release-result.txt').read_text(encoding='utf-8')
    if not result.startswith('PASS packaged '+jar.name+' '):
        raise RuntimeError(result)
    sha = hashlib.sha256(jar.read_bytes()).hexdigest()
    if sha != hashlib.sha256((mods/jar.name).read_bytes()).hexdigest():
        raise RuntimeError('Tested file does not match the candidate')
    with (dest/'release-result.txt').open('a', encoding='utf-8') as report:
        report.write('SHA256 '+sha+'\n')
    print(result.strip(),sha)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('version', choices=['1.16.5','1.20.1','1.21','1.21.4','1.21.5','1.21.1','1.21.6','1.21.8','1.21.11'])
    parser.add_argument('world', type=Path)
    parser.add_argument('output', type=Path)
    options = parser.parse_args()
    mode="release" if options.version=="1.21.11" else "legacy" if options.version=="1.21.1" else "check"
    os.environ.setdefault("QA_MODE",mode)
    launch(Path.cwd(), options.version, options.world.resolve(), options.output.resolve())
