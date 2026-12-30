import pathlib,subprocess,hashlib,json,os
P=pathlib.Path(__file__).parent.resolve()
pins={31:'b877e6b6a11f084d8fa0295f96e23387fa857a12f26cb911abc0e79c5e73f74f',32:'bce2eca8d562ad7eac293b1a9d2e4de69dbd3ba7d25a2bbceae369f436c0bfcf',33:'aa34e4eff87aaf58c65710f7bca57b8f53ea27c4cc3c37865b0ee7f3058294ff',34:'3d4f8b9795e9ff2c75e222420601ec34852e12e59d38b2af719938fd7ff2ac36',105:'33c5913544446d3e52fd181c099a966c09e58a415ed2e98d750e0c507db49a69',106:'dc8eb3f1d0777a907da6ba36e7d136bb5ed57e96b6f6eaedb049bbde3b34e14a',107:'b03ff304e6fc2a1353512a7aeca19afe77dde8067df6695f46af7c9bfbf2c498',108:'0f9e31c61c3bf4fdc808238672bf6b81a70c55534be2598b24486ad3f8c48e3d',109:'02319a029ebfe45cf1d5cbd520423e8efbecede35ed4121bc50b8b419a392ff9'}
index=(P/'INDEX.html').read_text();receipts=[]
for s,sha in pins.items():
 # Correct reproduction: original S109 planned.txt was sourced from official CSV, not TXT.
 ext='csv';relative=f'2m/all_targets_S{s:03d}_v1.{ext}'
 assert relative in index;url='https://tess.mit.edu/public/target_lists/'+relative;f=P/f'planned-S{s}.{ext}'
 marker=P/f'S{s}.REQUEST_STARTED';fd=os.open(marker,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600);os.close(fd)
 h=P/f'S{s}.headers';c=subprocess.run(['curl','--fail','--location','--max-time','45','--connect-timeout','12','--max-filesize','10000000','-sS','-D',str(h),'-o',str(f),'-w','%{http_code} %{time_total} %{size_download}',url],capture_output=True,text=True);actual=hashlib.sha256(f.read_bytes()).hexdigest()if f.exists()else None
 r={'sector':s,'source':url,'exit':c.returncode,'transfer':c.stdout.strip(),'expected_sha256':sha,'sha256':actual,'matches_prior':actual==sha,'bytes':f.stat().st_size if f.exists()else 0}
 receipts.append(r);(P/'ACQUISITION.json').write_text(json.dumps(receipts,indent=2,sort_keys=True)+'\n');print(r,flush=True)
 if c.returncode or not c.stdout.startswith('200 ')or actual!=sha:print('STOP, no retry',flush=True);break
