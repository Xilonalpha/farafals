"""Protected runner wrapper: private input, atomic authenticated encrypted SQLite custody only."""
import base64,contextlib,hashlib,hmac,json,os,pathlib,re,resource,sqlite3,subprocess,sys,tempfile
OPENSSL="/usr/bin/openssl"
SAFE_ENV={"PATH":"/usr/bin:/bin","LANG":"C","LC_ALL":"C"}
ENV_KEYS=("HATS_ROSTER_B64","HATS_ROSTER_SHA256","HATS_RECIPIENT_CERT_PEM")
def detach_environment():
    context={k:os.environ.get(k,"") for k in ("RUNNER_TEMP","GITHUB_SHA","GITHUB_RUN_ID","RUNNER_DEBUG")}
    secret=[os.environ.pop(k,"") for k in ENV_KEYS]
    os.environ.clear();os.environ.update(SAFE_ENV)
    return context,secret
LIVE_CONTEXT=detach_environment() if __name__=="__main__" else None
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"mast-gaia-hats-private-bulk-v1"))
import bulk
def need(ok):
    if not ok:raise ValueError("SECURE_GUARD")
def sha(data):return hashlib.sha256(data).hexdigest()
def openssl(*args,data=None):
    r=subprocess.run([OPENSSL,*args],input=data,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,env=SAFE_ENV,timeout=60,check=False)
    need(r.returncode==0);return r.stdout
def cert_check(cert,expected):
    need(re.fullmatch(r"[a-f0-9]{64}",expected) is not None and hmac.compare_digest(sha(cert.read_bytes()),expected))
    pub=openssl("x509","-in",str(cert),"-pubkey","-noout")
    desc=openssl("pkey","-pubin","-text","-noout",data=pub)
    need(b"Public-Key: (4096 bit)" in desc)
    need(openssl("version").startswith(b"OpenSSL 3."))
def encrypt(source,dest,cert):
    need(source.stat().st_size<=32*1024*1024)
    # AuthEnvelopedData is authenticated encryption; RSA-OAEP SHA256 wraps fresh content key.
    tmp=dest.with_suffix(".partial")
    need(not tmp.exists())
    try:
        openssl("cms","-encrypt","-binary","-in",str(source),"-out",str(tmp),"-outform","DER",
            "-aes-256-gcm","-recip",str(cert),"-keyopt","rsa_padding_mode:oaep","-keyopt","rsa_oaep_md:sha256","-keyopt","rsa_mgf1_md:sha256")
        structure=openssl("cms","-cmsout","-print","-inform","DER","-in",str(tmp))
        for token in (b"id-smime-ct-authEnvelopedData",b"aes-256-gcm",b"rsaesOaep",b"sha256"):
            need(token in structure)
        with tmp.open("rb") as f:os.fsync(f.fileno())
        os.replace(tmp,dest)
        fd=os.open(dest.parent,os.O_RDONLY)
        try:os.fsync(fd)
        finally:os.close(fd)
    finally:
        if tmp.exists():tmp.unlink()
def read_roster(raw_b64,expected):
    need(len(raw_b64)==7576 and re.fullmatch(r"[a-f0-9]{64}",expected) is not None)
    raw=base64.b64decode(raw_b64,validate=True)
    need(len(raw)==5680 and base64.b64encode(raw).decode("ascii")==raw_b64 and hmac.compare_digest(sha(raw),expected))
    items=raw.decode("ascii").splitlines()
    need(raw.endswith(b"\n") and len(items)==284 and all(re.fullmatch(r"[1-9][0-9]{0,18}",i) and int(i)<=2**63-1 for i in items))
    need(len(set(items))==284 and [int(x) for x in items]==sorted(map(int,items)))
    return raw
class SealedJournal(bulk.Journal):
    def __init__(self,path,identity,byte_limit,request_limit,cert,dest):
        super().__init__(path,identity,byte_limit,request_limit)
        self.cert=cert;self.dest=dest;self.snapshot=path.with_name("snapshot.sqlite")
        self.seal()
    def seal(self):
        # SQLite backup of committed transaction; ciphertext replaces prior checkpoint atomically.
        need(not self.snapshot.exists())
        try:
            db=sqlite3.connect(self.snapshot)
            try:self.db.backup(db)
            finally:db.close()
            encrypt(self.snapshot,self.dest,self.cert)
        finally:
            if self.snapshot.exists():self.snapshot.unlink()
    def reserve(self,n):
        super().reserve(n);self.seal() # immutable encrypted budget before each provider request
    def put(self,key,payload):
        super().put(key,payload);self.seal()
def run():
    os.umask(0o077);resource.setrlimit(resource.RLIMIT_CORE,(0,0))
    global LIVE_CONTEXT
    context,secret=LIVE_CONTEXT;LIVE_CONTEXT=None
    need(context["RUNNER_TEMP"] and context["RUNNER_DEBUG"]!="1")
    root=pathlib.Path(context["RUNNER_TEMP"]).resolve()
    head=context["GITHUB_SHA"];runid=context["GITHUB_RUN_ID"]
    expected_head=sys.argv[1];marker=json.loads(pathlib.Path(__file__).with_name("LIVE-ONCE.json").read_text());byte_limit=marker["byte_limit"];request_limit=marker["request_limit"]
    need(head==expected_head and re.fullmatch(r"[a-f0-9]{40}",head) is not None and runid.isdecimal() and byte_limit>0 and request_limit>0)
    # No tokens or workflow commands available to child processes; never log secret args/content.
    raw=read_roster(secret[0],secret[1]);cert_bytes=secret[2].encode("ascii");cert_sha=marker["recipient_cert_sha256"];del secret
    need(len(cert_bytes)<=8192)
    out=root/"mast-hats-sealed";out.mkdir(mode=0o700,exist_ok=False)
    with tempfile.TemporaryDirectory(prefix="mast-hats-plain-",dir=root) as work:
        w=pathlib.Path(work);roster=w/"roster";roster.write_bytes(raw);del raw
        cert=w/"recipient.pem";cert.write_bytes(cert_bytes);del cert_bytes
        cert_check(cert,cert_sha)
        ids,roster_sha=bulk.roster(roster)
        # Match local bulk identity for private Linux continuation; exact run receipt inside encrypted DB.
        modules=(bulk,bulk.z,bulk.q,bulk.h)
        binding=bulk.digest([bulk.h.sha(pathlib.Path(v.__file__).read_bytes()) for v in modules]+[sys.version,bulk.pa.__version__,bulk.q.np.__version__,bulk.h.yaml.__version__])
        j=SealedJournal(w/"state.sqlite",[roster_sha,binding],byte_limit,request_limit,cert,out/"checkpoint.cms")
        j.put("protected-run",{"head":head,"run_id":runid,"recipient_certificate_sha256":cert_sha,"source_binding":binding})
        try:
            result=bulk.execute(j,ids);j.put("protected-outcome",result)
            return True
        except bulk.h.Fail as e:
            j.put("protected-outcome",{"status":"INCOMPLETE","internal_category":str(e)})
            return False
        except Exception:
            j.put("protected-outcome",{"status":"INCOMPLETE_RUNTIME"})
            return False
        finally:j.db.close()
if __name__=="__main__":
    # All provider/library messages suppressed; caller prints only a fixed exit category.
    try:
        with open(os.devnull,"w") as sink,contextlib.redirect_stdout(sink),contextlib.redirect_stderr(sink):ok=run()
    except BaseException:ok=False
    raise SystemExit(0 if ok else 1)
