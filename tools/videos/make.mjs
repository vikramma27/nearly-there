// Makes the promotion videos: 1080 x 1920, 30 pictures a second, H.264 and AAC, ready for Reels, Shorts and the rest.
// usage: node make.mjs <folder with the voices> <folder for the videos> [names...] [--look 0,2.5,7]    (--look: one sheet with single pictures instead of a film)
import {spawn,execFileSync} from 'node:child_process'
import {writeFile,readFile,mkdir,rm,readdir} from 'node:fs/promises'
import {join,dirname} from 'node:path'
import {fileURLToPath} from 'node:url'
import {existsSync} from 'node:fs'
import os from 'node:os'
import {serve,browser} from './browser.mjs'
if(process.platform==='win32')os.setPriority(os.constants.priority.PRIORITY_LOW)
const here=dirname(fileURLToPath(import.meta.url)),top=join(here,'..','..'),flag=process.argv.indexOf('--look'),look=flag>0&&process.argv[flag+1],args=process.argv.slice(2,flag>0?flag:undefined),[voices,out,...some]=args
const all=(await readdir(join(here,'films'))).filter(f=>f.endsWith('.js')).map(f=>f.slice(0,-3)).sort(),names=some.length?all.filter(n=>some.some(s=>n.includes(s))):all
await mkdir(out,{recursive:true});const sink={}
// Two films fly through the 3D city of the front page. For the quiz its answer, the drawn way, must stay hidden at first.
const site=process.env.SITE||join(top,'site'),ride=async()=>{let c=await readFile(join(site,'assets/world.js'),'utf8');for(const[a,b]of[['al*(.86+.14*Math.sin(t/280))','al*(window.SHOW??1)*(.86+.14*Math.sin(t/280))'],['nr*.9,17','nr*.9*(window.SHOW??1),17']]){if(!c.includes(a))throw new Error('world.js has changed: '+a);c=c.replace(a,b)}return c}
const s=await serve({'/':here,'/font/':join(top,'look/src/main/res/font'),'/city.json':join(top,'app/src/main/assets/city.json'),'/voices/':voices,'/site/':site,'/site/assets/world.js':ride},async(p,b)=>{const[kind,id]=p.split('/');await sink[id][kind](b)}).catch(e=>{throw e})
const b=await browser()
const LIMIT=g=>`volume=${g.toFixed(2)}dB,alimiter=limit=.84:attack=2:release=60:level=false`
const measure=(f,g)=>{const r=spawn('ffmpeg',['-hide_banner','-i',f,'-af',(g===undefined?'':LIMIT(g)+',')+'ebur128=peak=true','-f','null','-']);let e='';r.stderr.on('data',d=>e+=d);return new Promise(y=>r.on('close',()=>y({loud:+(e.match(/I:\s+(-?[\d.]+) LUFS/g)||['I: -14']).at(-1).match(/-?[\d.]+/)[0]})))}
for(const n of names){const begun=Date.now(),t=await b.tab(s.at+'/stage.html',1080,1920);try{for(let i=0;i<100&&!await t.js('!!window.open_');i++)await new Promise(r=>setTimeout(r,50));const F=await t.js(`open_(${JSON.stringify(n)})`)
  if(look){const at=(look==='auto'?[...Array(12)].map((_,i)=>(i+.35)/12*F.seconds):look.split(',').map(Number)).filter(x=>x<F.seconds),l=[];sink[n]={frame:b=>l.push(b)};for(const x of at)await t.js(`shoot(${JSON.stringify(n)},${Math.floor(x*30)},${Math.floor(x*30)+1})`);const d=join(out,n+'-look');await mkdir(d,{recursive:true});for(let i=0;i<l.length;i++)await writeFile(join(d,String(i).padStart(2,'0')+'.jpg'),l[i]);console.log(n,F.seconds.toFixed(1)+' s',l.length+' pictures')}
  else{const wav=join(out,n+'.wav'),raw=join(out,n+'.raw.mp4'),file=join(out,n+'.mp4');sink[n]={sound:b=>writeFile(wav,b)};await t.js(`sound(${JSON.stringify(n)})`);const m=await measure(wav);let gain=-14-m.loud;for(let k=0;k<4;k++){const z=await measure(wav,gain);if(Math.abs(z.loud+14)<.4)break;gain=cl(gain-14-z.loud,-12,24)} // the limiter takes some of it away again
    const x=spawn('ffmpeg',['-v','error','-y','-f','image2pipe','-framerate','30','-c:v','mjpeg','-i','-','-i',wav,'-vf','scale=out_color_matrix=bt709:out_range=tv,format=yuv420p','-af',LIMIT(gain),'-c:v','libx264','-preset','medium','-crf','20','-maxrate','14M','-bufsize','28M','-g','60','-colorspace','bt709','-color_primaries','bt709','-color_trc','bt709','-c:a','aac','-b:a','192k','-ar','48000','-movflags','+faststart','-t',String(F.seconds),raw],{stdio:['pipe','inherit','inherit']}),done=new Promise(r=>x.on('close',r))
    sink[n].frame=async b=>{if(!x.stdin.write(b))await new Promise(r=>x.stdin.once('drain',r))};await t.js(`shoot(${JSON.stringify(n)},0,${F.frames})`);x.stdin.end();if(await done)throw new Error('ffmpeg failed');await rm(file,{force:true});const{rename}=await import('node:fs/promises');await rename(raw,file);await rm(wav);const z=await measure(file)
    console.log(`${n}: ${F.seconds.toFixed(1)} s, ${((await readFile(file)).length/1e6).toFixed(1)} MB, ${z.loud} LUFS (was ${m.loud}), made in ${Math.round((Date.now()-begun)/1000)} s`)}
  }catch(e){console.log('FAILED',n,e.message.split('\n').slice(0,6).join('\n'));process.exitCode=1}
  const bad=t.seen.filter(l=>l.startsWith('ERROR'));if(bad.length)console.log(bad.join('\n'));t.close()}
await b.close();s.close();process.exit()
function cl(t,a,b){return Math.max(a,Math.min(b,t))}
