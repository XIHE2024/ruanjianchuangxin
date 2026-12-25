"""Windows user-bound feedback keys. Never export private keys into the repository."""
import datetime as dt
import os
import ssl
import tempfile
import ipaddress
from pathlib import Path
import win32crypt
from cryptography import x509
from cryptography.x509.oid import NameOID
from cryptography.hazmat.primitives import serialization as ser, hashes
from cryptography.hazmat.primitives.asymmetric import rsa, padding
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

HOME = Path(os.environ["LOCALAPPDATA"]) / "YitongFeedback"
ASSETS = Path(__file__).resolve().parents[1] / "phone/app/src/main/assets"
PEM = ser.Encoding.PEM
NOW = dt.datetime.utcnow
LIMIT = 3800000

def protect(data):
    return win32crypt.CryptProtectData(data, "Yitong", None, None, None, 1)

def reveal(data):
    return win32crypt.CryptUnprotectData(data, None, None, None, 1)[1]

def private(key):
    return key.private_bytes(PEM, ser.PrivateFormat.PKCS8, ser.NoEncryption())

def load(name):
    return ser.load_pem_private_key(reveal((HOME / name).read_bytes()), password=None)

def subject(name):
    return x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, name)])

def cert(subject_name, issuer, key, days):
    return (x509.CertificateBuilder().subject_name(subject_name).issuer_name(issuer)
            .public_key(key.public_key()).serial_number(x509.random_serial_number())
            .not_valid_before(NOW()-dt.timedelta(days=2)).not_valid_after(NOW()+dt.timedelta(days=days)))

def init():
    HOME.mkdir(exist_ok=True,parents=True)
    files = [HOME/"ca.dpapi",HOME/"box.dpapi",ASSETS/"feedback-ca.pem",ASSETS/"feedback-box.der"]
    if any(p.exists() for p in files):
        raise SystemExit("Keys or public assets already exist. Refusing to overwrite.")
    ca, box = [rsa.generate_private_key(public_exponent=65537,key_size=3072) for _ in range(2)]
    name = subject("Yitong feedback LAN only")
    root = (cert(name,name,ca,3650).add_extension(x509.BasicConstraints(ca=True,path_length=0),True)
            .sign(ca,hashes.SHA256()))
    for path,data in zip(files,[protect(private(ca)),protect(private(box)),root.public_bytes(PEM),
                                box.public_key().public_bytes(ser.Encoding.DER,ser.PublicFormat.SubjectPublicKeyInfo)]):
        with path.open("xb") as f:
            f.write(data)

def tls(addresses):
    ca = load("ca.dpapi")
    root = x509.load_pem_x509_certificate((ASSETS/"feedback-ca.pem").read_bytes())
    assert root.public_key().public_numbers()==ca.public_key().public_numbers()
    key = rsa.generate_private_key(public_exponent=65537,key_size=2048)
    names = [x509.IPAddress(ipaddress.ip_address(ip)) for ip in set(addresses)|{"10.0.2.2"}]
    leaf = (cert(subject("Yitong receiver"),root.subject,key,7)
            .add_extension(x509.SubjectAlternativeName(names),False)
            .add_extension(x509.BasicConstraints(ca=False,path_length=None),True)
            .add_extension(x509.ExtendedKeyUsage([x509.ExtendedKeyUsageOID.SERVER_AUTH]),False)
            .sign(ca,hashes.SHA256()))
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    with tempfile.TemporaryDirectory(dir=HOME) as d:
        path=Path(d)/"leaf.pem"
        path.write_bytes(private(key)+leaf.public_bytes(PEM))
        context.load_cert_chain(str(path))
    return context

def unpack(key, blob):
    if not 416<=len(blob)<=LIMIT or blob[:4]!=b"YTF1":
        raise ValueError()
    secret=key.decrypt(blob[4:388],padding.OAEP(mgf=padding.MGF1(hashes.SHA256()),algorithm=hashes.SHA256(),label=None))
    return AESGCM(secret).decrypt(blob[388:400],blob[400:],b"YTF1")

if __name__=="__main__":
    import sys
    if sys.argv[1:]==["--init"]:
        init()
