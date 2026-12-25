{
const r=document.documentElement,$=i=>document.getElementById(i)
$('lang').onclick=()=>{const l=r.dataset.l==='ta'?'en':'ta';r.dataset.l=r.lang=l;try{localStorage.setItem('l',l)}catch(e){}}
// The code stays in this browser: nothing on this page sends it anywhere.
const c=(location.pathname.match(/^\/m\/([2-9A-HJKMNP-Za-hjkmnp-z]{8})\/?$/)||[])[1]
if(c){const k=c.toUpperCase();$('code').textContent=k.slice(0,4)+' '+k.slice(4);$('open').href=/Android/.test(navigator.userAgent)?`intent://join/m/${k}#Intent;scheme=nearlythere;package=app.nearlythere;end`:`nearlythere://join/m/${k}`}
else{$('has').hidden=true;$('bad').hidden=false}
$('other').hidden=/Android/.test(navigator.userAgent)
}
