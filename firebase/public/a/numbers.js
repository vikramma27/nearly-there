// The owner's page. The database gives the totals to nobody else, so this file may be read by anyone.
const $ = i => document.getElementById(i), DAY = 864e5, IST = 198e5;
// Downloads from before counting began: tests by the maker, not people.
const BEFORE = { phone: 23, watch: 5 };
const n = x => x.toLocaleString("en-IN"), date = (d, o) => new Date(d * DAY).toLocaleDateString("en-IN", { timeZone: "UTC", ...o });
const el = (t, x = {}, ...c) => { const e = Object.assign(document.createElement(t), x); e.append(...c); return e; };
const svg = (t, a = {}, ...c) => { const e = document.createElementNS("http://www.w3.org/2000/svg", t); for (const k in a) e.setAttribute(k, a[k]); e.append(...c); return e; };

export function downloads(releases) {
  const sum = re => releases.filter(r => /^v\d/.test(r.tag_name)).flatMap(r => r.assets).filter(a => re.test(a.name)).reduce((s, a) => s + a.download_count, 0);
  const watch = /watch.*\.apk$/, phone = /^(?!.*watch).*\.apk$/;
  return { phone: Math.max(0, sum(phone) - BEFORE.phone), watch: Math.max(0, sum(watch) - BEFORE.watch) };
}

export function totals(counts, months, now) {
  const today = Math.floor((now + IST) / DAY), c = counts || {}, of = (d, k) => c[d]?.[k] || 0, all = k => Object.keys(c).reduce((s, d) => s + of(d, k), 0);
  const t = new Date(now + IST), month = t.getUTCFullYear() * 100 + t.getUTCMonth() + 1;
  const days = Array.from({ length: 30 }, (_, i) => { const d = today - 29 + i; return { d, people: of(d, "people"), new: of(d, "new"), google: of(d, "google"), met: of(d, "met") }; });
  return { today: of(today, "people"), month: months?.[month]?.people || 0, people: all("new"), google: all("google"), met: all("met"), days, rows: Object.keys(c).map(Number).sort((a, b) => b - a).map(d => ({ d, people: of(d, "people"), new: of(d, "new"), google: of(d, "google"), met: of(d, "met") })) };
}

const some = (x, one, many) => `${n(x)} ${x === 1 ? one : many}`;
/** Only what is there is said. A zero is nothing to post about. */
export const post = (t, d) => [d?.phone && some(d.phone, "download", "downloads"), t.people && some(t.people, "person has", "people have") + " used it", t.met && some(t.met, "meetup", "meetups") + " where both really arrived"].filter(Boolean);

export function show(t, d) {
  $("gate").hidden = true; $("all").hidden = $("out").hidden = false;
  const tile = (v, name, more) => el("div", {}, el("b", { textContent: v == null ? "–" : n(v) }), el("i", { textContent: name }), el("small", { textContent: more }));
  $("tiles").replaceChildren(tile(d?.phone, "Downloads", d ? `and ${n(d.watch)} for the watch` : "GitHub does not answer now"), tile(t.people, "People", "ever, with an account"), tile(t.google, "Signed in", "with Google"),
    tile(t.today, "Active today", "used it today"), tile(t.month, "Active this month", "each person once"), tile(t.met, "Meetups", "where both arrived"));
  chart(t.days);
  $("table").replaceChildren(el("tr", {}, ...["Day", "People", "New", "Google", "Meetups"].map(x => el("th", { textContent: x }))), ...t.rows.map(r => el("tr", {}, ...[date(r.d, { day: "numeric", month: "short", year: "numeric" }), n(r.people), n(r.new), n(r.google), n(r.met)].map(x => el("td", { textContent: x })))));
  const lines = post(t, d);
  $("text").value = lines.length ? `Nearly There so far: ${lines.join(", ")}.\nA free Android app that finds a fair place to meet and shows who has really set off.\nhttps://vikramma27.github.io/nearly-there-app/` : "Nothing to post yet. The first people are nearly there.";
  $("copy").disabled = $("pic").disabled = !lines.length;
  $("copy").onclick = async () => { await navigator.clipboard.writeText($("text").value); $("copy").textContent = "Copied"; setTimeout(() => $("copy").textContent = "Copy the text", 1500); };
  $("pic").onclick = () => picture(lines);
}

function chart(days) {
  const W = Math.max(300, $("chart").clientWidth), H = W < 600 ? 190 : 240, L = 34, B = 26, top = Math.max(4, ...days.map(x => x.people)), step = (W - L) / days.length, y = v => (H - B) * (1 - v / top) + 6;
  const s = svg("svg", { viewBox: `0 0 ${W} ${H + 8}`, role: "img", "aria-label": "People a day in the last 30 days. The table below has every number." });
  for (const v of [0, Math.round(top / 2), top]) s.append(svg("line", { x1: L, x2: W, y1: y(v), y2: y(v) }), svg("text", { x: L - 8, y: y(v) + 4, "text-anchor": "end" }, n(v)));
  const say = x => $("tip").textContent = `${date(x.d, { weekday: "short", day: "numeric", month: "short" })}: ${some(x.people, "person", "people")}, ${n(x.new)} new, ${some(x.met, "meetup", "meetups")}`;
  days.forEach((x, i) => {
    const X = L + i * step, h = y(0) - y(x.people), w = Math.min(24, step - 2), r = Math.min(4, h), bx = X + (step - w) / 2;
    const g = svg("g", {}, svg("path", { class: "bar", d: h ? `M${bx} ${y(0)}V${y(x.people) + r}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}V${y(0)}z` : "" }), svg("rect", { class: "hit", x: X, y: 0, width: step, height: H }));
    if (i % (W < 600 ? 14 : 7) === 1 || i === 29) g.append(svg("text", { x: i === 29 ? W : X + step / 2, y: H + 4, "text-anchor": i === 29 ? "end" : "middle" }, date(x.d, { day: "numeric", month: "short" })));
    g.onpointerenter = g.onclick = () => { s.querySelector(".on")?.classList.remove("on"); g.classList.add("on"); say(x); };
    s.append(g);
  });
  $("chart").replaceChildren(s); say(days[29]);
}

async function picture(lines) {
  await document.fonts.load("750 100px Anek");
  const c = el("canvas", { width: 1080, height: 1350 }), g = c.getContext("2d");
  g.fillStyle = "#17153B"; g.fillRect(0, 0, 1080, 1350);
  g.fillStyle = "#FFC93C"; g.beginPath(); g.roundRect(80, 90, 210, 160, 44); g.fill(); g.beginPath(); g.moveTo(150, 240); g.lineTo(220, 240); g.lineTo(185, 295); g.fill();
  for (const [x, f] of [[145, "#E8452C"], [225, "#17153B"]]) { g.fillStyle = f; g.beginPath(); g.arc(x, 170, 21, 0, 7); g.fill(); }
  lines.forEach((l, i) => {
    const [, big, small] = l.match(/^(\S+) (.*)$/), y = 520 + i * 260;
    g.fillStyle = "#FFC93C"; g.font = "750 150px Anek"; g.fillText(big, 80, y); g.fillStyle = "#fff"; g.font = "600 50px Anek"; g.fillText(small, 84, y + 66, 900);
  });
  g.fillStyle = "#fff"; g.font = "750 64px Anek"; g.fillText("Nearly There", 80, 1240); g.font = "400 38px Anek"; g.fillStyle = "#C9C6E8"; g.fillText("Free for Android", 80, 1292);
  const url = URL.createObjectURL(await new Promise(r => c.toBlob(r))); el("a", { href: url, download: "nearly-there-numbers.png" }).click(); setTimeout(() => URL.revokeObjectURL(url), 5e3);
}

async function start() {
  const V = "https://www.gstatic.com/firebasejs/12.0.0/firebase-";
  const [{ initializeApp }, A, D] = await Promise.all(["app", "auth", "database"].map(x => import(`${V}${x}.js`)));
  const app = initializeApp(window.CONFIG), auth = A.getAuth(app), db = D.getDatabase(app);
  let stop = [];
  $("in").disabled = false;
  $("in").onclick = () => A.signInWithPopup(auth, new A.GoogleAuthProvider()).catch(e => { if (!/closed-by-user|cancelled/.test(e.code)) $("say").textContent = `That did not work (${e.code}). Please try again.`; });
  $("out").onclick = () => A.signOut(auth);
  A.onAuthStateChanged(auth, u => {
    stop.forEach(f => f()); stop = []; $("all").hidden = $("out").hidden = true; $("gate").hidden = false; $("in").hidden = !!u;
    if (!u) return void ($("say").textContent = "Only the owner of the app can see the numbers.");
    $("say").textContent = "One moment…";
    let counts, months, d; const draw = () => { if (counts !== undefined && months !== undefined && auth.currentUser === u) show(totals(counts, months, Date.now()), d); };
    const no = () => { $("out").hidden = false; $("say").textContent = `This account is not the owner's. Its number is ${u.uid}`; };
    stop = [D.onValue(D.ref(db, "counts"), s => { counts = s.val(); draw(); }, no), D.onValue(D.ref(db, "months"), s => { months = s.val(); draw(); }, no)];
    fetch("https://api.github.com/repos/vikramma27/nearly-there-app/releases?per_page=100").then(r => r.ok ? r.json() : Promise.reject()).then(r => { d = downloads(r); draw(); }).catch(() => {});
  });
}
if (window.CONFIG) start().catch(() => { $("say").textContent = "No connection. Please load the page again."; });
