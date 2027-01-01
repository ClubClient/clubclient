"""Audit production launch reports, input exercises, and UI contrast in the release screenshots."""
from pathlib import Path
from PIL import Image,ImageStat
import hashlib,json,re,sys
def verify(version,folder):
    first=version in ("1.16.5","1.20.1","1.21","1.21.1")
    n=26 if first else 25
    jar,=Path('versions',version,'build/libs').glob('club-*.jar')
    report=(folder/'release-result.txt').read_text(encoding="utf-8")
    sha=hashlib.sha256(jar.read_bytes()).hexdigest()
    assert report.splitlines()==[f'PASS packaged {jar.name} development=false world=joined release','SHA256 '+sha]
    steps=(folder/'steps.txt').read_text(encoding='utf-8')
    assert 'FAIL' not in steps and 'Exception' not in steps
    runs=[]
    for i in range(1,11):
        modules=[line.split(' ',2)[2] for line in steps.splitlines() if line.startswith(f"PASS {i} ")]
        assert len(modules)==len(set(modules))==n, (version,i,modules)
        runs.append(modules)
    assert all(r==runs[0] for r in runs)
    assert steps.count("THEME ")==10
    for signal in ('linked hands and animations','registered pling on sound manager','confirmed settings restore and backup'):
        assert steps.count('PASS-UI '+signal)==10,signal
    log=(folder/'run.log').read_text(errors="replace")
    warnings=[l for l in log.splitlines() if '[Club]' in l and ('WARN' in l or 'ERROR' in l)]
    assert not warnings and 'Mixin apply for mod club failed' not in log and '[Club] client initialized' in log,warnings
    shots=folder/'screenshots'
    files=['Sakura','Lite','LiteSettings','StarSettings','Appearance','Path']+['UI-'+str(i) for i in range(11)]
    if first:files+=['FPS-settings']
    metrics={}
    for name in files:
        with Image.open(shots/(name+'.png')) as frame:
            w,h=frame.size
            area=frame.crop((int(w*.24),int(h*.25),int(w*.76),int(h*.70)))
            mean=ImageStat.Stat(area).mean[:3]
            bright=sum(area.convert("L").histogram()[181:])
            metrics[name]=[*(round(k,1) for k in mean),bright]
            if name in ('Sakura','UI-0'):
                assert all(20<v<93 for v in mean) and 4700<bright<7300, (version,name,metrics[name])
            if name not in ('UI-9',):
                assert bright>450 and sum(mean)<335,(version,name,metrics[name])
    assert metrics['UI-0'][2] > metrics['Sakura'][2]+6,metrics
    return dict(game=version,file=jar.name,sha256=sha,passes=10,checks=10*n,modules=runs[0],screens=metrics)
if __name__=="__main__":
    for d in sys.argv[1:]:
        folder=Path(d)
        version=folder.name.split('-')[0]
        audit=verify(version,folder)
        (folder/'audit.json').write_text(json.dumps(audit,ensure_ascii=False,indent=2),encoding='utf-8')
        print(version,audit['checks'],len(audit['screens']),audit['sha256'])
