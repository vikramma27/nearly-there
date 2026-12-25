// Drives the Edge or Chrome that is already on this computer, without a window and without any package. Also serves the files.
import {spawn} from 'node:child_process'
import {createServer} from 'node:http'
import {readFile,mkdtemp,rm} from 'node:fs/promises'
import {existsSync} from 'node:fs'
import {join,extname,normalize} from 'node:path'
import {tmpdir} from 'node:os'
const KIND={'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8','.mjs':'text/javascript; charset=utf-8','.css':'text/css','.json':'application/json','.svg':'image/svg+xml','.webp':'image/webp','.png':'image/png','.jpg':'image/jpeg','.woff2':'font/woff2','.ttf':'font/ttf','.wav':'audio/wav','.bin':'application/octet-stream'}
/** places: {'/path/': 'folder', '/one.file': 'file' or a function that gives its contents}; post: (name, bytes) => what to do with what a page sends. */
export const serve=async(places,post)=>{const s=createServer(async(q,a)=>{const u=new URL(q.url,'http://x')
  if(q.method==='POST'){const b=[];for await(const c of q)b.push(c);await post(decodeURIComponent(u.pathname.slice(1)),Buffer.concat(b),u.searchParams);a.end('ok');return}
  const k=Object.keys(places).sort((a,b)=>b.length-a.length).find(k=>u.pathname.startsWith(k)),rest=k&&decodeURIComponent(u.pathname.slice(k.length)),f=k&&(typeof places[k]==='function'?places[k]:k.endsWith('/')?join(places[k],normalize(rest||'index.html')):places[k])
  try{const d=typeof f==='function'?await f():await readFile(f);a.writeHead(200,{'content-type':KIND[extname(u.pathname)||'.html']||'application/octet-stream','cache-control':'no-store'});a.end(d)}catch{a.writeHead(404);a.end()}})
  await new Promise(r=>s.listen(0,'127.0.0.1',r));return{at:`http://127.0.0.1:${s.address().port}`,close:()=>s.close()}}
const wait=ms=>new Promise(r=>setTimeout(r,ms))
export const browser=async()=>{const dir=await mkdtemp(join(tmpdir(),'nt-video-')),exe=['C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe','C:/Program Files/Google/Chrome/Application/chrome.exe','/usr/bin/google-chrome','/usr/bin/chromium'].find(existsSync)
  const p=spawn(exe,['--headless=new','--remote-debugging-port=0',`--user-data-dir=${dir}`,'--no-first-run','--no-default-browser-check','--enable-gpu','--ignore-gpu-blocklist','--force_high_performance_gpu','--disable-background-timer-throttling','--disable-renderer-backgrounding','--disable-backgrounding-occluded-windows','--force-color-profile=srgb','--hide-scrollbars','--mute-audio',...(process.platform==='linux'?['--no-sandbox']:[]),'about:blank'],{stdio:'ignore'})
  process.on('exit',()=>p.kill())
  let port;for(let i=0;i<150&&!port;i++){try{port=(await readFile(join(dir,'DevToolsActivePort'),'utf8')).split('\n')[0]}catch{await wait(100)}}
  const tab=async(url,w,h,scale=1)=>{const t=await(await fetch(`http://127.0.0.1:${port}/json/new?about:blank`,{method:'PUT'})).json(),ws=new WebSocket(t.webSocketDebuggerUrl);await new Promise(r=>ws.onopen=r)
    let n=0;const open={},seen=[];ws.onmessage=m=>{const d=JSON.parse(m.data);if(d.id){const[y,x]=open[d.id];delete open[d.id];d.error?x(new Error(d.error.message)):y(d.result)}else if(d.method==='Runtime.consoleAPICalled')seen.push(d.params.args.map(a=>a.value??a.description).join(' '));else if(d.method==='Runtime.exceptionThrown')seen.push('ERROR '+(d.params.exceptionDetails.exception?.description||d.params.exceptionDetails.text))}
    const call=(method,params={})=>new Promise((y,x)=>{open[++n]=[y,x];ws.send(JSON.stringify({id:n,method,params}))})
    const js=async e=>{const r=await call('Runtime.evaluate',{expression:e,awaitPromise:true,returnByValue:true});if(r.exceptionDetails)throw new Error(r.exceptionDetails.exception?.description||r.exceptionDetails.text);return r.result.value}
    await call('Runtime.enable');await call('Page.enable');await call('Emulation.setDeviceMetricsOverride',{width:w,height:h,deviceScaleFactor:scale,mobile:false})
    const before=s=>call('Page.addScriptToEvaluateOnNewDocument',{source:s}),go=async u=>{await call('Page.navigate',{url:u});for(let i=0;i<400;i++){await wait(50);if(await js('document.readyState==="complete"').catch(()=>0))return}}
    if(url)await go(url);return{call,js,go,before,seen,close:()=>ws.close()}}
  return{tab,close:async()=>{try{const v=await(await fetch(`http://127.0.0.1:${port}/json/version`)).json(),ws=new WebSocket(v.webSocketDebuggerUrl);await new Promise(r=>ws.onopen=r);ws.send('{"id":1,"method":"Browser.close"}')}catch{}await wait(700);p.kill();await rm(dir,{recursive:true,force:true}).catch(()=>{})}}}
