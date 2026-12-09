"""Build a signed phone helper from a verified Android cache candidate.

Needs JDK 17+, Android SDK 35/build-tools 35 and Gradle 8.9 on PATH or --gradle.
Private signing material is kept outside the source project and never exported.
"""
import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
from android_payload import previous_hashes, validate_baseline_manifest

ROOT = Path(__file__).resolve().parents[1]

RUNTIME_URL_PREFIX = 'https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/assets/launcher-runtime/'
RUNTIME_SLUG_RE = re.compile(r'(android-preview[0-9A-Za-z._-]+)$')
URL_RUNTIME_SLUG_RE = re.compile(r'/(android-preview[0-9A-Za-z._-]+)/')

def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()

def resolve_https_url(url, runtime_version, filename, label):
    slug_m = RUNTIME_SLUG_RE.search(runtime_version or '')
    expected_slug = slug_m.group(1) if slug_m else None
    raw = (url or '').strip()
    if not raw:
        if not expected_slug:
            raise RuntimeError(f'Cannot auto-derive {label} from runtimeVersion={runtime_version!r}')
        raw = f'{RUNTIME_URL_PREFIX}{expected_slug}/{filename}'
    if not raw.startswith('https://astralparty-xingshu.lanxichaxu.cn/'):
        raise RuntimeError(f'Invalid {label}: expected official XingShu HTTPS URL')
    if expected_slug:
        url_slug_m = URL_RUNTIME_SLUG_RE.search(raw)
        if url_slug_m and url_slug_m.group(1) != expected_slug:
            raise RuntimeError(f'{label} directory mismatch: {url_slug_m.group(1)!r} != {expected_slug!r}')
    return raw

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--manifest',type=Path,required=True)
    p.add_argument('--vanilla',type=Path,required=True)
    p.add_argument('--candidate-url',default=None)
    p.add_argument('--vanilla-url',default=None)
    p.add_argument('--gradle',default='gradle')
    p.add_argument('--sdk',type=Path,default=Path(os.environ.get('ANDROID_HOME','C:/Android/sdk')))
    p.add_argument('--out',type=Path,required=True)
    p.add_argument('--speed-micro',type=Path,default=None,help='Path to compiled XingShu.SpeedMicro.dll (embedded as assets/speed-micro.bin)')
    p.add_argument('--previous-manifest',type=Path,action='append',default=[],help='Additional intact local candidate for this exact game baseline')
    p.add_argument('--build-dir',type=Path,help='Optional empty ASCII-only build directory (Windows AIDL limitation)')
    p.add_argument('--offline',action='store_true',help='Pass --offline to Gradle to avoid slow network checks')
    a=p.parse_args()
    m=json.loads(a.manifest.read_text('utf8'))
    candidate_url=resolve_https_url(a.candidate_url,m.get('runtimeVersion',''),'candidate.__data','--candidate-url')
    vanilla_url=resolve_https_url(a.vanilla_url,m.get('runtimeVersion',''),'vanilla.__data','--vanilla-url')
    patch=Path(m['candidate'])
    speed_micro = a.speed_micro
    if speed_micro is None:
        default_micro = ROOT.parent / '星枢源码/XingShu-Dev/build/speed-micro/XingShu.SpeedMicro.dll'
        if default_micro.is_file():
            speed_micro = default_micro
    if speed_micro is None or not speed_micro.is_file():
        raise RuntimeError(f'Missing compiled XingShu.SpeedMicro.dll (pass --speed-micro): {speed_micro}')
    speed_micro_bytes = speed_micro.read_bytes()
    if len(speed_micro_bytes) < 2048 or len(speed_micro_bytes) > 256 * 1024 or speed_micro_bytes[:2] != b'MZ':
        raise RuntimeError(f'Invalid XingShu.SpeedMicro.dll payload: {speed_micro} ({len(speed_micro_bytes)} bytes)')
    speed_micro_sha = hashlib.sha256(speed_micro_bytes).hexdigest()
    assert m['package']=='com.feimo.astralparty' and m['appVersion']=='3.3.0'
    validate_baseline_manifest(m)
    assert sha(patch)==m['candidateSha256'] and sha(a.vanilla)==m['originalSha256']
    source=ROOT/'AndroidInstaller'
    assert (source/'app/src/main/assets/update-public-cert.txt').read_bytes() == (ROOT/'tools/update-public-cert.txt').read_bytes(), 'Desktop and Android update identities differ'
    if a.build_dir:
        project=a.build_dir.resolve()
        if project.exists() and any(project.iterdir()): raise RuntimeError('Build directory must be empty')
        project.mkdir(parents=True,exist_ok=True)
    else:
        import tempfile
        cache=Path(os.environ['LOCALAPPDATA'])/'XingShu/Build'
        cache.mkdir(parents=True,exist_ok=True)
        project=Path(tempfile.mkdtemp(prefix='android-installer-',dir=cache))
    # AIDL on Windows misdecodes non-ASCII paths; build a copy, keep source in place.
    if os.name=='nt' and not str(project).isascii(): raise RuntimeError('Select an ASCII-only --build-dir')
    shutil.copytree(source,project,dirs_exist_ok=True,ignore=shutil.ignore_patterns('build','.gradle','local.properties'))
    generated=project/'app/build/generated/payload'
    java=generated/'java/app/xingshu/installer/PayloadSpec.java'; java.parent.mkdir(parents=True,exist_ok=True)
    speed_asset=generated/'assets/speed-micro.bin'; speed_asset.parent.mkdir(parents=True,exist_ok=True)
    speed_asset.write_bytes(speed_micro_bytes)
    # Accept only verified payloads for this exact resource baseline.
    known=previous_hashes(m,a.previous_manifest)
    if not re.fullmatch('[a-f0-9]{64}',m.get('catalogSha256','')): raise RuntimeError('Missing audited official catalog hash')
    constants={
        'RELATIVE':m['bundleRelativePath'],
        'VERSION':m['runtimeVersion'],
        'VANILLA':m['originalSha256'],
        'PATCH':m['candidateSha256'],
        'CATALOG':m['catalogSha256'],
        'CANDIDATE_URL':candidate_url,
        'VANILLA_URL':vanilla_url,
        'SPEED_MICRO_SHA256':speed_micro_sha,
    }
    sizes={
        'CANDIDATE_SIZE':patch.stat().st_size,
        'VANILLA_SIZE':a.vanilla.stat().st_size,
        'SPEED_MICRO_SIZE':len(speed_micro_bytes),
    }
    java.write_text(
        'package app.xingshu.installer;\nfinal class PayloadSpec {\n'
        + ''.join('static final String '+k+' = '+json.dumps(v)+';\n' for k,v in constants.items())
        + ''.join(f'static final long {k} = {v}L;\n' for k,v in sizes.items())
        + 'static final String[] PREVIOUS = {'+','.join(json.dumps(v) for v in known)+'};\n}\n',
        encoding='utf8',
    )
    env=os.environ.copy(); env['ANDROID_HOME']=str(a.sdk)
    print('Build directory:',project,flush=True)
    gradle_cmd=[a.gradle,'--no-daemon','--console=plain']
    if a.offline: gradle_cmd.append('--offline')
    gradle_cmd+=['testReleaseUnitTest','assembleRelease']
    subprocess.run(gradle_cmd,cwd=project,env=env,check=True)
    unsigned=project/'app/build/outputs/apk/release/app-release-unsigned.apk'
    signing=Path(os.environ['LOCALAPPDATA'])/'XingShu/Signing'; signing.mkdir(parents=True,exist_ok=True)
    key=signing/'android-installer.jks'; secret=signing/'android-installer.password'
    if not key.exists():
        if secret.exists(): raise RuntimeError('Signing password exists without its key; inspect signing folder')
        import secrets
        secret.write_text(secrets.token_urlsafe(32),encoding='ascii')
        subprocess.run(['keytool','-genkeypair','-keystore',str(key),'-alias','xingshu','-keyalg','RSA','-keysize','3072',
                        '-validity','10000','-dname','CN=XingShu Android Installer','-storepass:file',str(secret),'-keypass:file',str(secret)],check=True)
    if not secret.exists(): raise RuntimeError('Missing local signing password; do not create a new key for an update')
    a.out.parent.mkdir(parents=True,exist_ok=True)
    aligned=a.out.with_suffix('.aligned.apk')
    bt=a.sdk/'build-tools/35.0.0'
    subprocess.run([str(bt/'zipalign.exe'),'-f','-p','4',str(unsigned),str(aligned)],check=True)
    subprocess.run([str(bt/'apksigner.bat'),'sign','--ks',str(key),'--ks-key-alias','xingshu','--ks-pass','file:'+str(secret),'--out',str(a.out),str(aligned)],check=True)
    subprocess.run([str(bt/'apksigner.bat'),'verify','--verbose','--print-certs',str(a.out)],check=True)
    aligned.unlink()
    Path(str(a.out)+'.sha256').write_text(sha(a.out)+'  '+a.out.name+'\n',encoding='utf8')
    print('READY:',a.out,sha(a.out))

if __name__=='__main__': main()
