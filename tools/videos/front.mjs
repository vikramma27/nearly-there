// Films the front page, picture by picture: the clock of the page is moved by hand, so the clip never stutters.
// usage: node front.mjs <folder of the site> <out.mp4> [--tall] [--parts 4] [--look 3,12,30]
// --look: only single pictures at these seconds. --parts: so many browsers at once; each needs about 1 GB of memory.
import {spawn} from 'node:child_process'
import {writeFile,rm} from 'node:fs/promises'
import {serve,browser} from './browser.mjs'
import os from 'node:os'
os.setPriority(os.constants.priority.PRIORITY_LOW) // the computer stays usable
const[site,out]=process.argv.slice(2),tall=process.argv.includes('--tall'),look=process.argv.includes('--look')&&process.argv[process.argv.indexOf('--look')+1].split(',').map(Number)
const FPS=60,[w,h,scale]=tall?[432,768,2.5]:[1920,1080,1],PARTS=+(process.argv.includes('--parts')&&process.argv[process.argv.indexOf('--parts')+1])||1
// Where the page stands at which second: [seconds, part of the page, how far through it].
const PLAN=[[0,'film',0],[2.6,'film',0],[33.5,'film',.93],[36,'film',.955],[38.2,'film',1],[39.6,'says',0],[43.8,'says',.72],[45,'says',.92],[46.6,'how',0],[54.6,'how',.97],[56.6,'up',0],[68,'up',1],[70,'private',0],[75,'private',1],[76.6,'get',0],[80,'get',0]]
const LONG=PLAN.at(-1)[0]
const HAND=`(()=>{const real=requestAnimationFrame.bind(window),now=performance.now.bind(performance);let v=null,q=[],n=1e9
window.requestAnimationFrame=f=>v===null?real(f):(q.push([++n,f]),n);const drop=cancelAnimationFrame.bind(window);window.cancelAnimationFrame=i=>{q=q.filter(x=>x[0]!==i);drop(i)};performance.now=()=>v===null?now():v
window.HAND={take(){v=now()},real,step(ms,y){v+=ms;scrollTo({top:y,behavior:'instant'});window.dispatchEvent(new Event('scroll'));const l=q;q=[];for(const x of l)x[1](v)
for(const a of document.getAnimations()){const e=a.effect.getComputedTiming().endTime,t=(a.HELD?a.currentTime:(a.pause(),a.HELD=1,0))+ms;t>=e?a.finish():a.currentTime=t}}}})()`
// A page that is not in front gets no pictures from the browser: every part has a browser of its own.
const s=await serve({'/':site},()=>{})
const open=async()=>{const b=await browser(),t=await b.tab(null,w,h,scale);await t.before(HAND);await t.go(s.at+'/index.html');for(let i=0;i<300&&!await t.js('document.documentElement.classList.contains("on")');i++)await new Promise(r=>setTimeout(r,60))
  await t.js(`(async()=>{await document.fonts.ready;document.documentElement.style.scrollBehavior='auto';WORLD.sharp=[${tall?2.5:1.6},4];
  const at=k=>{const e=document.querySelector('.'+k),y=e.getBoundingClientRect().top+scrollY;return[y,Math.max(0,e.offsetHeight-innerHeight)]},P=${JSON.stringify(PLAN)}.map(([t,k,f])=>{if(k==='end')return[t,document.body.scrollHeight-innerHeight];const[y,d]=at(k);return[t,Math.min(y+d*f,document.body.scrollHeight-innerHeight)]})
  const m=P.map((p,i)=>i&&i<P.length-1?(d=>{const a=(P[i][1]-P[i-1][1])/(P[i][0]-P[i-1][0]),b=(P[i+1][1]-P[i][1])/(P[i+1][0]-P[i][0]);return a*b<=0?0:2*a*b/(a+b)})():0)
  window.WAY=t=>{t=Math.min(t,P.at(-1)[0]);let i=0;while(i<P.length-2&&t>P[i+1][0])i++;const[a,ya]=P[i],[c,yc]=P[i+1],d=c-a,u=(t-a)/d,u2=u*u,u3=u2*u;return(2*u3-3*u2+1)*ya+(u3-2*u2+u)*d*m[i]+(-2*u3+3*u2)*yc+(u3-u2)*d*m[i+1]}
  HAND.take();for(let i=0;i<4;i++)await new Promise(r=>HAND.real(r));window.AT=0
  window.TO=async(t,big)=>{while(AT<t-1e-6){const d=Math.min(t-AT,big);AT+=d;HAND.step(d*1000,WAY(AT));if(big>.02)await new Promise(r=>HAND.real(r))}}})()`);t.end=()=>b.close();return t}
const shot=async t=>Buffer.from((await t.call('Page.captureScreenshot',{format:'jpeg',quality:96})).data,'base64')
if(look){const l=[...look].sort((a,b)=>a-b);await Promise.all([0,1,2].map(async k=>{const t=await open();for(const x of l.slice(Math.ceil(l.length*k/3),Math.ceil(l.length*(k+1)/3))){await t.js(`TO(${Math.max(0,x-1.5)},.08)`);await t.js(`TO(${x},1/60)`);await writeFile(out.replace(/\.\w+$/,`-${String(x).padStart(2,'0')}.jpg`),await shot(t))}if(t.seen.length)console.log(t.seen.join('\n'));await t.end()}))}
else{const all=Math.round(LONG*FPS),files=[],begun=Date.now();await Promise.all([...Array(PARTS)].map(async(_,k)=>{const a=Math.round(all*k/PARTS),e=Math.round(all*(k+1)/PARTS),f=files[k]=`${out}.${k}.mp4`
    const x=spawn('ffmpeg',['-v','error','-y','-f','image2pipe','-framerate',FPS,'-c:v','mjpeg','-i','-','-an','-vf','scale=out_color_matrix=bt709:out_range=tv,format=yuv420p','-c:v','libx264','-preset','slow','-threads','2','-crf',23,'-g',FPS*2,'-colorspace','bt709','-color_primaries','bt709','-color_trc','bt709',f],{stdio:['pipe','inherit','inherit']}),done=new Promise(r=>x.on('close',r))
    const t=await open();await t.js(`TO(${Math.max(0,a/FPS-2.5)},.08)`);await t.js(`TO(${a/FPS},1/60)`)
    for(let i=a;i<e;i++){await t.js(`TO(${i/FPS},1)`);if(!x.stdin.write(await shot(t)))await new Promise(r=>x.stdin.once('drain',r))}
    x.stdin.end();await done;if(t.seen.length)console.log(t.seen.join('\n'));await t.end()}))
  await writeFile(out+'.txt',files.map(f=>`file '${f.split(/[\\/]/).pop()}'`).join('\n'));await new Promise(r=>spawn('ffmpeg',['-v','error','-y','-f','concat','-i',out+'.txt','-c','copy','-movflags','+faststart',out],{stdio:'inherit'}).on('close',r));for(const f of[...files,out+'.txt'])await rm(f);console.log(out,LONG+' s','made in',Math.round((Date.now()-begun)/1000)+' s')}
s.close();process.exit()
