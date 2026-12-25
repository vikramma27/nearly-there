// Every sound of the videos, calculated from nothing: no recordings, no samples, no licences. Only the speech comes from outside (voice.py).
import{rnd,cl}from'./kit.js'
const RATE=48000,hz=n=>440*Math.pow(2,(n-69)/12)
const NAMES={C:0,D:2,E:4,F:5,G:7,A:9,B:11}
/** 'A3', 'F#4', 'Bb2' or a number of hertz. */
export const f=n=>typeof n==='number'?n:hz(NAMES[n[0]]+(n[1]==='#'?1:n[1]==='b'?-1:0)+12*(+n.at(-1)+1))
export const studio=seconds=>{const c=new OfflineAudioContext(2,Math.ceil(seconds*RATE),RATE),G=(v,to)=>{const g=c.createGain();g.gain.value=v;g.connect(to);return g}
  const press=c.createDynamicsCompressor();press.threshold.value=-13;press.knee.value=8;press.ratio.value=3.2;press.attack.value=.004;press.release.value=.14;press.connect(c.destination)
  const bus={voice:G(1.35,press),fx:G(.8,press),music:G(.55,press)}
  const r=rnd(3),noise=c.createBuffer(1,RATE*3,RATE),nd=noise.getChannelData(0);for(let i=0;i<nd.length;i++)nd[i]=r()*2-1
  const room=(len,dark)=>{const b=c.createBuffer(2,RATE*len,RATE);for(let k=0;k<2;k++){const d=b.getChannelData(k);let y=0;for(let i=0;i<d.length;i++){const u=i/d.length;y+=(r()*2-1-y)*(dark*(1-u)+.03);d[i]=y*Math.pow(1-u,3.2)*(i<200?i/200:1)}}const v=c.createConvolver();v.buffer=b;v.connect(G(.9,press));return v}
  const hall=room(2.8,.35),small=room(.55,.8)
  const env=(p,t,a,d,g,hold)=>{p.setValueAtTime(0,t);p.linearRampToValueAtTime(g,t+a);if(hold){p.setValueAtTime(g,Math.max(t+a,t+d-hold));p.linearRampToValueAtTime(0,t+d)}else p.setTargetAtTime(0,t+a,Math.max(.004,(d-a)/5))}
  const send=(node,o)=>{let n=node;if(o.pan){const p=c.createStereoPanner();p.pan.value=cl(o.pan,-1,1);n.connect(p);n=p}n.connect(bus[o.bus||'fx']);if(o.hall)n.connect(G(o.hall,hall));if(o.room)n.connect(G(o.room,small))}
  const s={c,bus,seconds}
  /** One tone. o: type, gain, a (attack), hold (keeps its strength, then this long to fade), to (slides there), in (within), lp/hp/bp (filter), q, pan, hall, room, bus, vib. */
  s.tone=(t,n,d,o={})=>{if(t<0||t>=seconds)return s;const x=c.createOscillator(),g=c.createGain();x.type=o.type||'sine';x.frequency.setValueAtTime(f(n),t);if(o.to)x.frequency.exponentialRampToValueAtTime(Math.max(1,f(o.to)),t+(o.in||d));if(o.detune)x.detune.value=o.detune;if(o.vib){const l=c.createOscillator(),m=G(o.vib,x.detune);l.frequency.value=o.vibf||5.5;l.connect(m);l.start(t);l.stop(t+d+.1)}
    let h=x;for(const k of['lp','hp','bp'])if(o[k]){const q=c.createBiquadFilter();q.type={lp:'lowpass',hp:'highpass',bp:'bandpass'}[k];q.frequency.setValueAtTime(o[k],t);if(o[k+'2'])q.frequency.exponentialRampToValueAtTime(o[k+'2'],t+(o.in||d));q.Q.value=o.q||.8;h.connect(q);h=q}
    h.connect(g);env(g.gain,t,o.a??.004,d,o.gain??.3,o.hold);send(g,o);x.start(t);x.stop(t+d+(o.hold?.05:.4));return s}
  /** Noise through a filter that can move. o as above, with kind and f, f2. */
  s.hiss=(t,d,o={})=>{if(t<0||t>=seconds)return s;const x=c.createBufferSource(),q=c.createBiquadFilter(),g=c.createGain();x.buffer=noise;x.loop=true;x.playbackRate.value=o.rate||1;q.type=o.kind||'bandpass';q.frequency.setValueAtTime(o.f||1000,t);if(o.f2)q.frequency.exponentialRampToValueAtTime(o.f2,t+(o.in||d));q.Q.value=o.q??.8;x.connect(q).connect(g);env(g.gain,t,o.a??.002,d,o.gain??.3,o.hold);send(g,o);x.start(t,r()*2.5);x.stop(t+d+(o.hold?.05:.3));return s}
  // Drums
  s.kick=(t,g=.9,o={})=>s.tone(t,o.f||150,.34,{to:44,in:.09,gain:g,bus:'music',a:.001,...o}).hiss(t,.012,{f:3500,gain:g*.25,bus:'music'})
  s.snare=(t,g=.45)=>s.tone(t,210,.13,{to:150,gain:g*.7,bus:'music',type:'triangle'}).hiss(t,.2,{kind:'highpass',f:1600,gain:g,bus:'music',room:.2})
  s.clap=(t,g=.4)=>{for(const k of[0,.011,.023])s.hiss(t+k,.05,{f:1500,q:1.2,gain:g,bus:'music',room:.3});return s.hiss(t+.03,.17,{f:1300,q:1,gain:g*.8,bus:'music',room:.4})}
  s.hat=(t,g=.13,open)=>s.hiss(t,open?.22:.045,{kind:'highpass',f:8200,gain:g,bus:'music',pan:.15})
  s.shaker=(t,g=.07)=>s.hiss(t,.07,{kind:'highpass',f:6000,gain:g,a:.02,bus:'music',pan:-.25})
  s.rim=(t,g=.25)=>s.tone(t,1750,.03,{type:'triangle',gain:g,bus:'music',room:.2}).tone(t,420,.03,{type:'square',gain:g*.3,bus:'music'})
  /** The parai and thavil sort of drum: a hard slap and a tuned skin. */
  s.parai=(t,g=.6,deep)=>s.tone(t,deep?165:310,deep?.3:.14,{to:deep?92:230,in:.06,type:'triangle',gain:g,a:.001,bus:'music',room:.25}).hiss(t,.05,{f:deep?900:2600,q:.7,gain:g*.55,bus:'music',room:.2})
  // Notes
  s.bass=(t,n,d,g=.42,o={})=>s.tone(t,n,d,{type:'sawtooth',lp:420,lp2:160,q:3,gain:g,hold:.04,bus:'music',...o}).tone(t,n,d,{gain:g*.7,hold:.04,bus:'music'})
  s.pluck=(t,n,d=.4,g=.22,o={})=>s.tone(t,n,d,{type:'triangle',gain:g,bus:'music',hall:.12,...o}).tone(t,f(n)*2,d*.5,{gain:g*.35,bus:'music',...o})
  s.keys=(t,ns,d,g=.12,o={})=>{for(const n of ns)s.tone(t,n,d,{gain:g,bus:'music',hall:.15,...o}).tone(t,f(n)*2,d*.6,{gain:g*.3,bus:'music'}).tone(t,f(n)*7,.06,{gain:g*.18,bus:'music'});return s}
  s.pad=(t,ns,d,g=.07,o={})=>{for(const n of ns)for(const e of[-7,6])s.tone(t,n,d,{type:'sawtooth',detune:e,lp:o.lp||900,gain:g,a:o.a??Math.min(.5,d*.3),hold:o.rel??Math.min(.6,d*.3),bus:'music',hall:.3,pan:e/14});return s}
  s.brass=(t,ns,d,g=.12)=>{for(const n of ns)for(const e of[-9,0,8])s.tone(t,n,d,{type:'sawtooth',detune:e,lp:500,lp2:2600,in:.09,q:1,gain:g,a:.025,hold:.12,bus:'music',hall:.25});return s}
  s.chip=(t,n,d,g=.1,type='square')=>s.tone(t,n,d,{type,gain:g,a:.001,hold:.012,bus:'music'})
  s.bell=(t,n,g=.2,d=1.2,o={})=>{const b=f(n);for(const[m,k,l]of[[1,1,1],[2.76,.42,.6],[5.4,.22,.35],[8.9,.1,.2]])s.tone(t,b*m,d*l,{gain:g*k,hall:.35,...o});return s}
  // Things that happen
  s.pop=(t,p=1,g=.5)=>s.tone(t,320*p,.09,{to:900*p,in:.05,gain:g,room:.15})
  s.blip=(t,p=1,g=.25)=>s.tone(t,880*p,.12,{gain:g,room:.2}).tone(t+.07,1320*p,.18,{gain:g,room:.3})
  s.click=(t,g=.4,p=1)=>s.hiss(t,.012,{f:3200*p,q:1.5,gain:g}).tone(t,1200*p,.018,{gain:g*.4,type:'triangle'})
  s.tick=(t,g=.3,p=1)=>s.hiss(t,.008,{f:4800*p,q:4,gain:g*1.6,room:.2}).tone(t,2400*p,.02,{gain:g*.35})
  s.key=(t,g=.45,k=0)=>{const p=.86+.3*r();return s.hiss(t,.018,{f:2500*p,q:1.4,gain:g,room:.25}).tone(t,190*p,.05,{to:120,gain:g*.55,type:'triangle',room:.2}).hiss(t+.055+.02*r(),.012,{f:3900*p,q:2,gain:g*.35,room:.2}).tone(t+.002,k?105:140*p,.07,{gain:g*(k?.9:.35)})}
  s.flap=(t,g=.3,pan=0)=>{const p=.8+.45*r();return s.hiss(t,.016,{f:1900*p,q:1.3,gain:g,pan,room:.25}).hiss(t+.012,.01,{f:4200*p,q:2,gain:g*.5,pan}).tone(t,310*p,.024,{type:'triangle',gain:g*.5,pan})}
  s.whoosh=(t,d=.5,g=.35,o={})=>s.hiss(t,d,{f:o.f||350,f2:o.f2||2600,in:d*.8,q:.9,a:d*.55,gain:g,hold:d*.4,...o})
  s.riser=(t,d,g=.25)=>s.hiss(t,d,{f:300,f2:7000,q:1.6,a:d*.94,hold:.03,gain:g}).tone(t,110,d,{type:'sawtooth',to:880,lp:300,lp2:5000,a:d*.92,hold:.03,gain:g*.3})
  s.boom=(t,g=.9,o={})=>s.tone(t,92,1.7,{to:31,in:.5,gain:g,a:.002,hall:.4,...o}).hiss(t,.5,{kind:'lowpass',f:700,f2:70,gain:g*.6,hall:.4}).hiss(t,.03,{f:2400,gain:g*.3})
  s.thud=(t,g=.6)=>s.tone(t,120,.18,{to:52,in:.08,gain:g,a:.001,room:.25}).hiss(t,.05,{kind:'lowpass',f:900,gain:g*.6,room:.3})
  s.ding=(t,g=.25)=>s.bell(t,'E6',g,1.1).bell(t+.13,'B6',g*.8,1.4)
  s.good=(t,g=.2)=>{['C5','E5','G5','C6'].forEach((n,i)=>s.bell(t+i*.075,n,g,1.1));return s}
  s.bad=(t,g=.3)=>s.tone(t,196,.22,{type:'square',lp:900,gain:g,hold:.03}).tone(t+.24,147,.42,{type:'square',lp:800,gain:g,hold:.05})
  s.paper=(t,d=.4,g=.3)=>{for(let k=0;k<d*46;k++){const u=t+r()*d;s.hiss(u,.012+.03*r(),{kind:'highpass',f:2200+3800*r(),gain:g*(.25+.75*r()),pan:r()*.6-.3})}return s.hiss(t,d,{kind:'highpass',f:3200,gain:g*.3,a:d*.3,hold:d*.3})}
  s.scratch=(t,d,g=.2)=>s.hiss(t,d,{f:2600+900*r(),f2:3500+900*r(),q:1.7,a:.015,hold:.02,gain:g,room:.15}).hiss(t,d,{f:900,q:1,a:.015,hold:.02,gain:g*.35})
  s.step=(t,g=.3)=>s.tone(t,105,.07,{to:62,gain:g}).hiss(t,.05,{f:900+500*r(),gain:g*.4,room:.2})
  /** A small motor. from, to: revolutions, as a tone. */
  s.motor=(t,d,g=.16,from=62,to=96,o={})=>s.tone(t,from,d,{type:'sawtooth',to,lp:700,q:2,a:.08,hold:.12,gain:g,vib:35,vibf:23,...o}).tone(t,from*1.5,d,{type:'square',to:to*1.5,lp:520,a:.08,hold:.12,gain:g*.45,...o}).hiss(t,d,{kind:'lowpass',f:500,a:.08,hold:.12,gain:g*.4,...o})
  s.horn=(t,d=.22,g=.2,n=1)=>s.tone(t,440*n,d,{type:'square',lp:2300,gain:g,a:.01,hold:.03,room:.25}).tone(t,554*n,d,{type:'square',lp:2300,gain:g*.8,a:.01,hold:.03,room:.25})
  /** What the watch makes the wrist feel, made audible: the very patterns of the app (engine, Buzz). */
  s.buzz=(t,times,strong,g=.55)=>{times.forEach((ms,i)=>{if(strong[i])s.tone(t,164,ms/1000,{type:'square',lp:420,gain:g*strong[i]/255,a:.012,hold:.03,vib:20,vibf:47,room:.12}).tone(t,82,ms/1000,{gain:g*strong[i]/255,a:.012,hold:.03});t+=ms/1000});return s}
  s.heart=(t,g=.7)=>s.tone(t,72,.2,{to:42,gain:g,a:.004}).tone(t+.22,64,.24,{to:38,gain:g*.75,a:.004})
  s.water=(t,d,g=.2)=>s.hiss(t,d,{kind:'highpass',f:1500,gain:g*.6,a:.2,hold:.25}).hiss(t,d,{f:700,q:.6,gain:g*.4,a:.2,hold:.25})
  s.drop=(t,p=1,g=.35)=>s.tone(t,500*p,.12,{to:1500*p,in:.05,gain:g,room:.35})
  s.air=(t,d,g=.05,k=500)=>s.hiss(t,d,{kind:'lowpass',f:k,q:.3,a:Math.min(1.5,d*.3),hold:Math.min(1.5,d*.3),gain:g,rate:.7})
  s.crickets=(t,d,g=.03)=>{for(let u=t;u<t+d;u+=.52+.2*r())for(let k=0;k<4;k++)s.tone(u+k*.045,4300,.03,{gain:g,pan:.5,hall:.1});return s}
  /** Speech; the music makes room for it. */
  const wavs={};s.load=async(names,url)=>{await Promise.all(names.map(async n=>{const b=await(await fetch(url(n))).arrayBuffer();wavs[n]=await c.decodeAudioData(b)}))}
  s.speak=(l,o={})=>{const x=c.createBufferSource(),g=G(o.gain??1,bus.voice);x.buffer=wavs[l.name];let n=x;if(o.hp||o.lp){for(const[k,ty]of[['hp','highpass'],['lp','lowpass']])if(o[k]){const q=c.createBiquadFilter();q.type=ty;q.frequency.value=o[k];n.connect(q);n=q}}n.connect(g);if(o.hall)g.connect(G(o.hall,hall));if(o.room)g.connect(G(o.room,small));x.start(l.at);bus.music.gain.setTargetAtTime(.24,Math.max(0,l.at-.09),.04);bus.music.gain.setTargetAtTime(.55,l.end+.04,.12);return s}
  /** One line, cut at the given seconds; every piece is spoken at its own time. */
  s.pieces=(l,times,cuts)=>{const b=wavs[l.name];times.forEach((t,i)=>{const a=i?cuts[i-1]:0,z=i<cuts.length?cuts[i]:b.duration,x=c.createBufferSource(),g=G(0,bus.voice);x.buffer=b;x.connect(g);g.connect(G(.18,small));g.gain.setValueAtTime(0,t);g.gain.linearRampToValueAtTime(1.1,t+.008);g.gain.setValueAtTime(1.1,t+z-a-.02);g.gain.linearRampToValueAtTime(0,t+z-a);x.start(t,a,z-a);bus.music.gain.setTargetAtTime(.24,Math.max(0,t-.09),.04);bus.music.gain.setTargetAtTime(.55,t+z-a+.04,.12)});return s}
  /** Calls fn(time, step) for every sixteenth between two moments. */
  s.beat=(from,to,bpm,fn)=>{const d=60/bpm/4;for(let i=0,t=from;t<to-.001;i++,t=from+i*d)fn(t,i);return s}
  s.wav=async()=>{const b=await c.startRendering(),n=b.length,o=new DataView(new ArrayBuffer(44+n*4)),w=(p,q)=>[...q].forEach((e,i)=>o.setUint8(p+i,e.charCodeAt(0)));w(0,'RIFF');o.setUint32(4,36+n*4,true);w(8,'WAVEfmt ');o.setUint32(16,16,true);o.setUint16(20,1,true);o.setUint16(22,2,true);o.setUint32(24,RATE,true);o.setUint32(28,RATE*4,true);o.setUint16(32,4,true);o.setUint16(34,16,true);w(36,'data');o.setUint32(40,n*4,true);const L=b.getChannelData(0),R=b.getChannelData(1);for(let i=0,p=44;i<n;i++){o.setInt16(p,cl(L[i],-1,1)*32767,true);o.setInt16(p+2,cl(R[i],-1,1)*32767,true);p+=4}return o.buffer}
  return s}
