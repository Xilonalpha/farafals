"""AIP association custody only, fixed public fixture, no network/credentials.
Caller must prove complete one-candidate association and exact prior DR2 request
hashes before sealing. This records a fresh AIP relation, not old ESA raw identity.
"""
import hashlib
import os
import re
import stat
import struct
import subprocess
import time

OPENSSL="/usr/bin/openssl"
KEY_SHA="128ef6785299e8cfbc9b33817505df55dff70986c22bcd253e9f5d8b59eaa54b"
FIXTURE_TIC=150428135
COUNT_SHA="39e44bf350b81d6ec3b3c1ad145548058977f5d5eff74bfcec1f19c2a51685ea"
FULL_SHA="638d455c1fb236ec90dc8cd167591053436ea24c09f1509bff321eed8bc6ef52"
DOMAIN=b"SINTESYS_AIP_ASSOCIATION_RECEIPT_V1\0"
RECEIPT=struct.Struct(">QQQQ32s32s32s32s32s")
FILENAME="association-receipt.oaep"
TEMP=".association-receipt.partial"
# Never pass the caller's environment: GAIA, GitHub token, OpenSSL config and
# proxy variables are not inherited by the child.
CHILD_ENV={"PATH":"/usr/bin:/bin","LANG":"C","LC_ALL":"C"}
class CustodyError(Exception):
    pass
def need(x):
    if not x:raise CustodyError("AIP_ASSOCIATION_CUSTODY_FAILED")
def sha(s):
    need(type(s) is str and re.fullmatch(r"[a-f0-9]{64}",s) is not None)
    return bytes.fromhex(s)

def encrypt(public_pem,payload):
    need(type(payload) is bytes and len(payload)==len(DOMAIN)+RECEIPT.size and len(payload)<=446)
    fd=os.open(public_pem,os.O_RDONLY|os.O_NOFOLLOW)
    try:
        info=os.fstat(fd);need(stat.S_ISREG(info.st_mode) and info.st_size==800)
        raw=os.read(fd,801);need(len(raw)==800 and hashlib.sha256(raw).hexdigest()==KEY_SHA)
        os.lseek(fd,0,os.SEEK_SET)
        key="/proc/self/fd/"+str(fd)
        p=subprocess.run([OPENSSL,"pkey","-pubin","-in",key,"-text","-noout"],
            capture_output=True,timeout=10,env=CHILD_ENV.copy(),pass_fds=(fd,))
        need(p.returncode==0 and p.stdout.startswith(b"Public-Key: (4096 bit)\n"))
        os.lseek(fd,0,os.SEEK_SET)
        p=subprocess.run([OPENSSL,"pkeyutl","-encrypt","-pubin","-inkey",key,
            "-pkeyopt","rsa_padding_mode:oaep","-pkeyopt","rsa_oaep_md:sha256","-pkeyopt","rsa_mgf1_md:sha256"],
            input=payload,capture_output=True,timeout=10,env=CHILD_ENV.copy(),pass_fds=(fd,))
        need(p.returncode==0 and len(p.stdout)==512)
        return p.stdout
    finally:os.close(fd)

def preflight(public_pem):
    # Prove key usability before any provider request, discard test ciphertext.
    try:encrypt(public_pem,DOMAIN+bytes(RECEIPT.size))
    except Exception:raise CustodyError("AIP_ASSOCIATION_CUSTODY_FAILED") from None

def seal(public_pem,*,tic,dr2,dr3,utc_start,tic_lookup_response_sha,aip_bridge_request_sha,
         aip_bridge_response_sha,prior_esa_count_sha,prior_esa_full_sha,output_dir):
    try:
        need(type(tic) is int and tic==FIXTURE_TIC)
        need(all(type(v) is int and 0<v<2**63 for v in (dr2,dr3,utc_start)))
        need(utc_start<=int(time.time()) and prior_esa_count_sha==COUNT_SHA and prior_esa_full_sha==FULL_SHA)
        payload=DOMAIN+RECEIPT.pack(tic,dr2,dr3,utc_start,sha(tic_lookup_response_sha),
            sha(aip_bridge_request_sha),sha(aip_bridge_response_sha),sha(prior_esa_count_sha),sha(prior_esa_full_sha))
        ciphertext=encrypt(public_pem,payload)
        fd=os.open(output_dir,os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW)
        try:
            need(stat.S_IMODE(os.fstat(fd).st_mode)==0o700 and not os.listdir(fd))
            # Private directory, no overwrite, content flushed before publication.
            part=os.open(TEMP,os.O_WRONLY|os.O_CREAT|os.O_EXCL|os.O_NOFOLLOW,0o600,dir_fd=fd)
            try:
                with os.fdopen(part,"wb") as stream:
                    stream.write(ciphertext);stream.flush();os.fsync(stream.fileno())
                os.link(TEMP,FILENAME,src_dir_fd=fd,dst_dir_fd=fd,follow_symlinks=False)
            finally:os.unlink(TEMP,dir_fd=fd)
            os.fsync(fd)
            read_fd=os.open(FILENAME,os.O_RDONLY|os.O_NOFOLLOW,dir_fd=fd)
            try:need(os.read(read_fd,513)==ciphertext)
            finally:os.close(read_fd)
        finally:os.close(fd)
        return {"encrypted_association_receipt_sha256":hashlib.sha256(ciphertext).hexdigest(),
                "encrypted_association_receipt_bytes":len(ciphertext),
                "association_provider":"AIP","historical_esa_raw_identity_proven":False}
    except Exception:raise CustodyError("AIP_ASSOCIATION_CUSTODY_FAILED") from None
