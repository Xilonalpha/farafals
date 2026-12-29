"""Re-materialize original FITS only from MAST; run from checkout/work root."""
import csv,hashlib,pathlib,subprocess
def digest(p):
    with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
here=pathlib.Path(__file__).parent
for row in csv.DictReader((here/'all-inputs.tsv').open(),delimiter='\t'):
    for side in ('A','B'):
        p=pathlib.Path(row['file'+side]);expected=row['sha'+side]
        if p.exists() and digest(p)==expected: continue
        p.parent.mkdir(parents=True,exist_ok=True)
        s=p.with_suffix(p.suffix+'.part')
        # FITS paths are known from the original MAST product manifest.
        url='https://mast.stsci.edu/api/v0.1/Download/file?uri=mast:TESS/product/'+p.name
        subprocess.run(['curl','-fsSL','--retry','2','--max-time','180',url,'-o',str(s)],check=True)
        assert digest(s)==expected,str(p)
        s.replace(p)
