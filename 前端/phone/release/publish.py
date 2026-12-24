"""Validate a locally signed release in a fresh runner. Signing keys never enter Actions."""
import base64, hashlib, json, os, pathlib, re, subprocess, tempfile
from check import verify

def run(*args):
    return subprocess.check_output(args)

def github(*args):
    return run('gh','api',*args)

def main():
    repo='repos/XIHE2024/ruanjianchuangxin'
    rid=os.environ['DRAFT_ID']
    assert rid.isdigit()
    path=f'{repo}/releases/{rid}'
    draft=json.loads(github(path))
    assert draft['draft'] and not draft['prerelease'] and len(draft['assets'])==1
    payload,signature=re.findall(r'<!-- yitong1 (\S+) (\S+) -->',draft['body'])[0]
    data=base64.b64decode(payload,validate=True)
    item=json.loads(data)
    asset=draft['assets'][0]
    cert='release/public.pem'
    fingerprint='c54d9ca52aba9e6d5bcebf492eaddfd64dc63608b1fa60c7fc35eb4fe1ca495f'
    assert hashlib.sha256(run('openssl','x509','-in',cert,'-outform','DER')).hexdigest()==fingerprint
    with tempfile.TemporaryDirectory() as tmp:
        temp=pathlib.Path(tmp)
        (temp/'pub').write_bytes(run('openssl','x509','-in',cert,'-noout','-pubkey'))
        (temp/'sig').write_bytes(base64.b64decode(signature,validate=True))
        (temp/'data').write_bytes(data)
        run('openssl','dgst','-sha256','-verify',temp/'pub','-signature',temp/'sig',temp/'data')
        assert item['kind'] in ('app','model') and item['package']=='com.xihe.yitong' and item['engine']==1
        assert re.fullmatch(r'\d+\.\d+\.\d+',item['version'])
        assert item['tag']==draft['tag_name']==f"yitong-{item['kind']}-v{item['version']}"
        app=item['kind']=='app'
        assert item['name']==asset['name']==(f"Yitong-{item['version']}.apk" if app else f"Yitong-Qwen3-{item['version']}.gguf")
        assert asset['state']=='uploaded' and asset['size']==item['size'] and asset['digest']=='sha256:'+item['sha256']
        assert not app or draft['target_commitish']==os.environ['GITHUB_SHA']
        local=temp/item['name']
        with local.open('wb') as out:
            subprocess.run(['gh','api','-H','Accept: application/octet-stream',f"{repo}/releases/assets/{asset['id']}"],stdout=out,check=True)
        with local.open('rb') as inp:
            assert hashlib.file_digest(inp,'sha256').hexdigest()==item['sha256']
        if app:
            verify(local)
            sdk=pathlib.Path(os.environ['ANDROID_HOME'])/'build-tools'
            tools=sdk/'35.0.1'
            if not (tools/'apksigner').is_file():
                run(sdk.parent/'cmdline-tools/latest/bin/sdkmanager','build-tools;35.0.1')
            signature=run(tools/'apksigner','verify','--print-certs-pem',local).decode()
            pem,=re.findall(r'-----BEGIN CERTIFICATE-----(.*?)-----END CERTIFICATE-----',signature,re.S)
            assert hashlib.sha256(base64.b64decode(pem)).hexdigest()==fingerprint
            info=run(tools/'aapt','dump','badging',local).decode()
            assert f"package: name='com.xihe.yitong' versionCode='{item['code']}' versionName='{item['version']}'" in info
            gradle=pathlib.Path('app/build.gradle.kts').read_text()
            assert f"versionCode={item['code']}\n" in gradle and f"versionName=\"{item['version']}\"" in gradle
        else:
            with local.open('rb') as src:
                assert src.read(4)==b'GGUF'
    current=json.loads(github(path))
    assert current['draft'] and current['body']==draft['body'] and current['tag_name']==item['tag']
    assert len(current['assets'])==1 and current['assets'][0]['id']==asset['id']
    github(path,'--method','PATCH','-F','draft=false','-f','tag_name='+item['tag'],
           '-f','target_commitish='+draft['target_commitish'],'-f','make_latest='+('true' if app else 'false'))
    print('Published', item['tag'])

if __name__=='__main__':
    main()
