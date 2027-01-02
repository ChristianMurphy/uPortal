const pw=require('playwright'),fs=require('fs'),http=require('http'),path=require('path');
const dist=__dirname+'/build/dist';const man=JSON.parse(fs.readFileSync(dist+'/manifest.json'));
const entry=Object.values(man).find(e=>e.name==='up-html-editor'&&e.isEntry).file;
const srv=http.createServer((q,r)=>{const f=path.join(dist,q.url.split('?')[0]);
 if(q.url.startsWith('/assets/')&&fs.existsSync(f)){r.setHeader('content-type',f.endsWith('css')?'text/css':'text/javascript');return r.end(fs.readFileSync(f))}
 if(q.url==='/'){r.setHeader('content-type','text/html');return r.end(`<!doctype html><script type=module src="/${entry}"></script><div id=from contenteditable><p class="x" style="color:red" onclick="x()">b <b>c</b> <i>d</i> <span style="font-size:40px">e</span><a href="https://example.org/" target=_blank>f</a></p><p>second</p></div><up-html-editor locale="en-US" context-path="/uPortal" label="C"><textarea name=c>&lt;p>alpha&lt;/p></textarea></up-html-editor>`)}
 r.setHeader('content-type','application/json');r.end('{"messages":{}}')}).listen(0);
(async()=>{const name=process.argv[2];const b=await pw[name].launch();const p=await b.newPage();
 await p.goto('http://localhost:'+srv.address().port);await p.locator('[data-tool="line"]').waitFor();
 console.log(name,'synthetic event:',await p.evaluate(()=>{const d=new DataTransfer();d.setData('text/html','<p>x</p>');const e=new ClipboardEvent('paste',{clipboardData:d});return JSON.stringify({data:!!e.clipboardData,same:e.clipboardData===d,types:[...(e.clipboardData?.types??[])],html:e.clipboardData?.getData('text/html')})}));
 console.log(name,'synthetic event after dispatch:',await p.evaluate(()=>{const d=new DataTransfer();d.setData('text/html','<p>x</p>');let out;document.body.addEventListener('paste',e=>{out=JSON.stringify({types:[...(e.clipboardData?.types??[])],html:e.clipboardData?.getData('text/html')})},{once:true});document.body.dispatchEvent(new ClipboardEvent('paste',{clipboardData:d,bubbles:true}));return out}));
 await p.evaluate(()=>{document.addEventListener('paste',e=>{window.seen={trusted:e.isTrusted,types:[...e.clipboardData.types],html:e.clipboardData.getData('text/html')}},true)});
 await p.locator('#from p').first().click();await p.keyboard.press('Control+a');await p.keyboard.press('Control+c');
 await p.locator('.ProseMirror').click();await p.keyboard.press('Control+a');await p.waitForTimeout(100);await p.keyboard.press('Control+v');await p.waitForTimeout(500);
 console.log(name,'real paste, clipboard:',JSON.stringify(await p.evaluate(()=>window.seen)));
 console.log(name,'real paste, stored:',await p.evaluate(()=>document.querySelector('textarea').value));
 await b.close();srv.close()})().catch(e=>{console.log(String(e));process.exit(1)});
