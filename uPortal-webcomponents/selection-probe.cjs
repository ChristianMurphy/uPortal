// usage: node probe.js browser runs
const pw=require('playwright'),fs=require('fs'),http=require('http'),path=require('path');
const dist=process.env.DIST||__dirname+'/build/dist';
const man=JSON.parse(fs.readFileSync(dist+'/manifest.json'));
const entry=Object.values(man).find(e=>e.name==='up-html-editor'&&e.isEntry).file;
const srv=http.createServer((q,r)=>{const f=path.join(dist,q.url.split('?')[0]);
 if(q.url.startsWith('/assets/')&&fs.existsSync(f)){r.setHeader('content-type',f.endsWith('css')?'text/css':'text/javascript');return r.end(fs.readFileSync(f))}
 if(q.url==='/'){r.setHeader('content-type','text/html');return r.end(`<!doctype html><script type=module src="/${entry}"></script><up-html-editor locale="en-US" context-path="/uPortal" label="C"><textarea name=c>&lt;p>alpha beta&lt;/p></textarea></up-html-editor>`)}
 r.setHeader('content-type','application/json');r.end('{"messages":{}}')}).listen(0);
(async()=>{const name=process.argv[2]||'chromium',n=+process.argv[3]||10;const b=await pw[name].launch();
const p=await b.newPage();
const cases=[['fast',0,0],['busy key 150ms, click +60ms',150,60],['busy key 300ms, click +120ms',300,120],['busy key 100ms, click +200ms',100,200]];
for(const how of ['End','mouse','tab'])for(const [label,busy,gap] of cases){const got={};for(let i=0;i<n;i++){
 await p.goto('http://localhost:'+srv.address().port);
 const line=p.locator('[data-tool="line"]');await line.waitFor();const bx=await line.boundingBox();
 const tx=await p.locator('.ProseMirror p').boundingBox();
 await p.locator('.ProseMirror').click();await p.keyboard.press('Control+a');await p.waitForTimeout(350);
 await p.evaluate(ms=>{let on=true;for(const t of ['keydown','mousedown'])addEventListener(t,e=>{if(!on||!ms)return;on=false;const s=performance.now();while(performance.now()-s<ms);},true)},busy);
 const jobs=[how==='mouse'?p.mouse.click(tx.x+tx.width-20,tx.y+tx.height/2):p.keyboard.press('End')];
 if(gap)await new Promise(r=>setTimeout(r,gap));
 if(how==='tab'){jobs.push(p.keyboard.press('Alt+F10'));jobs.push(p.keyboard.press('End'));}
 else jobs.push(p.mouse.click(bx.x+bx.width/2,bx.y+bx.height/2));
 await Promise.all(jobs);
 if(how==='tab'){const t=[...await p.locator('.tool').all()];await line.focus();await p.keyboard.press('Enter');}
 await p.waitForTimeout(150);
 const v=await p.evaluate(()=>document.querySelector('textarea').value);got[v]=(got[v]||0)+1}
 console.log(name,how,label,JSON.stringify(got));}
await b.close();srv.close()})();
