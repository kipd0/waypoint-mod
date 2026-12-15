#!/usr/bin/env python3
"""Build release jars with JDK 25, Fabric Tiny Remapper, and Mojang's official names."""
import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parent
CACHE = Path(os.getenv('BEACON_CACHE', ROOT / '.cache')).resolve()
OUT = ROOT / 'dist'
FABRIC = 'https://maven.fabricmc.net/net/fabricmc/'
VERSIONS = {
    '26.3': ('0.169.4', '543fe0bcae4c7a43d49e711460523e3c4f6253a7c668a9f9b09288e90053d475'),
    '26.2': ('0.161.2', '4bedc5106b3d27aa77f55a2c496249279e8051ce206935a7e30dba2c9bac040f'),
    '1.21.11': ('0.141.7', '63bcf20cf433fd6eade427be0303827b0b84c2bc48669a40037276c5e339c6be')
}
LIBS = {'gson', 'guava', 'failureaccess', 'joml', 'brigadier', 'datafixerupper', 'slf4j-api',
        'authlib', 'jspecify', 'fastutil'}
MODULES = ('fabric-api-base-', 'fabric-key-', 'fabric-lifecycle-events-', 'fabric-rendering-v1-',
           'fabric-command-api-v2-')


def run(*args):
    subprocess.run([str(a) for a in args], cwd=ROOT, check=True)


def fetch(file, url, digest=None):
    path = CACHE / file
    path.parent.mkdir(exist_ok=True, parents=True)
    def valid(p):
        if not digest:
            return True
        algo = hashlib.sha1 if len(digest) == 40 else hashlib.sha256
        return algo(p.read_bytes()).hexdigest() == digest
    if path.exists() and valid(path):
        return path
    print('Downloading', file, flush=True)
    tmp = path.with_suffix(path.suffix + '.part')
    for attempt in range(3):
        try:
            with urllib.request.urlopen(url, timeout=120) as r, tmp.open('wb') as out:
                shutil.copyfileobj(r, out)
            if not valid(tmp):
                raise ValueError('Checksum mismatch for ' + url)
            tmp.replace(path)
            return path
        except OSError:
            if attempt == 2:
                raise
    raise RuntimeError(url)


def remap(src, dest, ns1, ns2, *cp):
    run('java', '-jar', CACHE/'tiny.jar', src, dest, CACHE/'joined.tiny', ns1, ns2, *cp)


def prepare_legacy(client, api, mapping):
    tiny = fetch('tiny.jar', FABRIC+'tiny-remapper/0.12.3/tiny-remapper-0.12.3-fat.jar',
                 '703a3d340f4e06e850efbfd05ce4fbee3e367c4a59d48486504f7341410f4be5')
    inter = fetch('inter.jar', FABRIC+'intermediary/1.21.11/intermediary-1.21.11-v2.jar',
                  'f45b9530d0becae596fd48743e3ee1733cc2cdc69128cdb7d8d3571de163ab87')
    named, namedapi = CACHE/'named.jar', CACHE/'named-api-with-commands.jar'
    if not (CACHE/'joined.tiny').exists():
        with zipfile.ZipFile(inter) as z:
            (CACHE/'inter.tiny').write_bytes(z.read('mappings/mappings.tiny'))
        run('java', '-cp', tiny, ROOT/'tools/Mappings.java', CACHE/'inter.tiny', mapping, CACHE/'joined.tiny')
    if not named.exists():
        remap(client, named, 'official', 'named')
    if not namedapi.exists():
        merged = CACHE/'modules.jar'
        with zipfile.ZipFile(merged, 'w') as bundle:
            for part in api:
                with zipfile.ZipFile(part) as z:
                    for name in z.namelist():
                        if name.startswith('net/fabricmc/fabric/api/') and name.endswith('.class'):
                            bundle.writestr(name, z.read(name))
        remap(merged, namedapi, 'intermediary', 'named')
    return named, [namedapi]


def dependencies(version):
    meta = json.loads(fetch('versions.json', 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json').read_bytes())
    entry = next(v for v in meta['versions'] if v['id'] == version)
    data = json.loads(fetch(version+'.json', entry['url'], entry['sha1']).read_bytes())
    client = data['downloads']['client']
    mc = fetch(version+'.jar', client['url'], client['sha1'])
    loader = fetch('loader.jar', FABRIC+'fabric-loader/0.20.1/fabric-loader-0.20.1.jar',
                   'd0c5a082e07410aaff9de7ab196aa6b4236002870f9ba3ad5c1260fcce5110ad')
    ver, digest = VERSIONS[version]
    av = ver+'+'+version
    fat = fetch(version+'-api.jar', FABRIC+'fabric-api/fabric-api/'+av+'/fabric-api-'+av+'.jar', digest)
    api = []
    with zipfile.ZipFile(fat) as z:
        for name in z.namelist():
            if Path(name).name.startswith(MODULES) and name.endswith('.jar'):
                dest = CACHE/('api-'+version)/Path(name).name
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(z.read(name))
                api.append(dest)
    def library(d):
        a = d['downloads']['artifact']
        return fetch('libs/'+Path(a['path']).name, a['url'], a['sha1'])
    with concurrent.futures.ThreadPoolExecutor(5) as pool:
        libs = list(pool.map(library, [d for d in data['libraries'] if d['name'].split(':')[1] in LIBS]))
    if version == '1.21.11':
        mapping = data['downloads']['client_mappings']
        mc, api = prepare_legacy(mc, api, fetch(version+'.txt', mapping['url'], mapping['sha1']))
    return [mc, loader, *api, *libs]


def pack(folder, path):
    with zipfile.ZipFile(path, 'w') as jar:
        for item in sorted(folder.rglob('*')):
            if item.is_file():
                info = zipfile.ZipInfo(item.relative_to(folder).as_posix())
                jar.writestr(info, item.read_bytes(), compress_type=zipfile.ZIP_DEFLATED)


def build(version):
    print('Building for Minecraft', version, flush=True)
    legacy = version == '1.21.11'
    target = 21 if legacy else 25
    cp = dependencies(version)
    dest = OUT/('BeaconTrail-'+version+'.jar')
    with tempfile.TemporaryDirectory() as temp:
        temp = Path(temp)
        classes = temp/'classes'
        sources = [p for d in ['src', 'src121' if legacy else 'src26'] for p in (ROOT/d).rglob('*.java')]
        javac = ['javac', '-proc:none', '--release', target, '-encoding', 'UTF-8', '-cp']
        classpath = os.pathsep.join(map(str, cp))
        run(*javac, classpath, '-d', classes, *sources)
        tests = temp/'tests'
        run(*javac, str(classes)+os.pathsep+classpath, '-d', tests, *(ROOT/'tests').rglob('*.java'))
        run('java', '-ea', '-cp', os.pathsep.join([str(tests), str(classes), classpath]), 'dev.beacontrail.Checks')
        shutil.copytree(ROOT/'resources', classes, dirs_exist_ok=True)
        meta = classes/'fabric.mod.json'
        meta.write_text(meta.read_text().replace('@GAME@', version).replace('@JAVA@', str(target))
                        .replace('@API@', VERSIONS[version][0]), encoding='utf-8')
        packed = temp/'mod.jar'
        pack(classes, packed)
        if legacy:
            release = temp/'remapped.jar'
            remap(packed, release, 'named', 'intermediary', *cp)
            packed = release
        with zipfile.ZipFile(packed) as jar:
            assert not jar.testzip()
            assert json.loads(jar.read('fabric.mod.json'))['depends']['minecraft'] == '='+version
        shutil.copyfile(packed, dest)
    print('Built', dest.name, flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('versions', nargs='*', help='26.3, 26.2, 1.21.11 (default all)')
    args = parser.parse_args()
    OUT.mkdir(exist_ok=True)
    for version in args.versions or VERSIONS:
        if version not in VERSIONS:
            parser.error('Unknown version '+version)
        build(version)
