// Who may read and write what. Every test uses the real rules file and Google's own database emulator.
import { test, before, beforeEach, after } from "node:test";
import { readFileSync } from "node:fs";
import { initializeTestEnvironment, assertFails as no, assertSucceeds as yes } from "@firebase/rules-unit-testing";
import { ref, get, set, update, remove, serverTimestamp } from "firebase/database";

const M = "abcdefghij0123456789", CODE = "ABCD2345", HOUR = 3600e3;
const cafe = { n: "Cafe", lat: 13.082680, lon: 80.270718 }, park = { n: "Park", lat: 13.05, lon: 80.25 };
let env, host, guest, thief, nobody;
const at = (db, p) => p ? ref(db, p) : ref(db);
const person = (name, x = {}) => ({ name, device: `device-${name}`, mode: "TWO_WHEELER", ...x });
/** Puts a state in place without rules. */
const given = (x = {}, live) => env.withSecurityRulesDisabled(async c => {
  const { created = Date.now(), ...rest } = x;
  await set(at(c.database(), `meetups/${M}`), { host: "host", guest: "guest", created, people: { host: person("host"), guest: person("guest") }, ...rest });
  if (live) await set(at(c.database(), `live/${M}`), live);
});
const agreed = { likes: { host: { n1: cafe }, guest: { n1: cafe } }, venue: { id: "n1", ...cafe } };
const riding = { ...agreed, people: { host: person("host", { trip: "SHARING" }), guest: person("guest", { trip: "SHARING" }) } };
const pos = (who, x = {}) => ({ lat: 13.1, lon: 80.2, at: serverTimestamp(), d: `device-${who}`, ...x });

before(async () => {
  env = await initializeTestEnvironment({ projectId: "demo-nearlythere", database: { rules: readFileSync("database.rules.json", "utf8"), host: "127.0.0.1", port: 9000 } });
  [host, guest, thief] = ["host", "guest", "thief"].map(u => env.authenticatedContext(u).database());
  nobody = env.unauthenticatedContext().database();
});
beforeEach(() => env.clearDatabase());
after(() => env.cleanup());

test("create, invite and join", async () => {
  await yes(set(at(host, `meetups/${M}`), { host: "host", created: serverTimestamp(), cats: "CAFE,PARK" }));
  await yes(set(at(host, `codes/${CODE}`), { m: M, until: Date.now() + 2.9 * HOUR }));
  await yes(get(at(guest, `codes/${CODE}`)));
  await yes(set(at(guest, `meetups/${M}/guest`), "guest"));
  await yes(set(at(guest, `meetups/${M}/people/guest`), person("Kavin", { start: { lat: 13, lon: 80, rough: false } })));
  await yes(get(at(guest, `meetups/${M}`)));
});

test("a meetup cannot be created for somebody else, with an old date or already filled in", async () => {
  await no(set(at(thief, `meetups/${M}`), { host: "host", created: serverTimestamp() }));
  await no(set(at(host, `meetups/${M}`), { host: "host", created: Date.now() + HOUR }));
  await no(set(at(host, `meetups/${M}`), { host: "host", created: serverTimestamp(), guest: "guest" }));
  await no(set(at(host, `meetups/${M}`), { host: "host", created: serverTimestamp(), extended: true }));
  await no(set(at(host, `meetups/${M}`), { host: "host", created: serverTimestamp(), junk: "x" }));
  await no(set(at(host, "meetups/short"), { host: "host", created: serverTimestamp() }));
  await no(set(at(nobody, `meetups/${M}`), { host: "host", created: serverTimestamp() }));
});

test("A7 a third person reads nothing and writes nothing", async () => {
  await given(riding, { host: { lat: 1, lon: 1, at: 1, d: "x" }, guest: { lat: 1, lon: 1, at: 1, d: "x" } });
  for (const db of [thief, nobody]) {
    for (const p of ["", "meetups", "live", "codes", `meetups/${M}`, `meetups/${M}/people/host`, `meetups/${M}/people/guest/start`, `meetups/${M}/venue`, `live/${M}`, `live/${M}/host`]) await no(get(at(db, p)));
    await no(set(at(db, `live/${M}/host`), pos("host"))); await no(set(at(db, `live/${M}/thief`), pos("host"))); await no(remove(at(db, `live/${M}/host`)));
    await no(set(at(db, `meetups/${M}/guest`), "thief")); await no(set(at(db, `meetups/${M}/host`), "thief")); await no(remove(at(db, `meetups/${M}`)));
    await no(set(at(db, `meetups/${M}/people/thief`), person("t"))); await no(set(at(db, `meetups/${M}/likes/thief/n1`), cafe));
    await no(set(at(db, `meetups/${M}/closed`), { by: "thief", why: "ended" })); await no(set(at(db, `meetups/${M}/extended`), true)); await no(remove(at(db, `meetups/${M}/venue`)));
  }
});

test("each person writes only their own things", async () => {
  await given(riding);
  await yes(set(at(host, `live/${M}/host`), pos("host", { eta: 600, weak: false }))); await no(set(at(host, `live/${M}/guest`), pos("guest"))); await no(set(at(guest, `live/${M}/host`), pos("host")));
  await no(update(at(host, `live/${M}`), { host: pos("host"), guest: pos("guest") }));
  await no(set(at(host, `meetups/${M}/people/guest/name`), "x")); await no(remove(at(host, `meetups/${M}/people/guest`))); await no(set(at(guest, `meetups/${M}/likes/host/n2`), park));
  await no(set(at(host, `meetups/${M}`), { host: "host", created: Date.now() })); await no(update(at(guest, `meetups/${M}`), { host: "guest" })); await no(remove(at(guest, `meetups/${M}`)));
  await no(set(at(host, `meetups/${M}/guest`), "thief")); await no(set(at(host, `meetups/${M}/created`), serverTimestamp()));
});

test("E12 E14 joining: third person, own link, closed, expired", async () => {
  const open = x => given({ guest: null, people: null, ...x });
  await open(); await no(set(at(host, `meetups/${M}/guest`), "host")); await no(set(at(guest, `meetups/${M}/guest`), "someoneElse")); await yes(set(at(guest, `meetups/${M}/guest`), "guest")); await no(set(at(thief, `meetups/${M}/guest`), "thief"));
  await open({ closed: { by: "host", why: "cancelled" } }); await no(set(at(guest, `meetups/${M}/guest`), "guest"));
  await open({ created: Date.now() - 3 * HOUR - 1000 }); await no(set(at(guest, `meetups/${M}/guest`), "guest"));
  await no(set(at(guest, "meetups/zzzzzzzzzz0123456789/guest"), "guest"));
});

test("E12 two people join at the same moment: exactly one gets in", async () => {
  await given({ guest: null, people: null });
  const r = await Promise.allSettled([set(at(guest, `meetups/${M}/guest`), "guest"), set(at(thief, `meetups/${M}/guest`), "thief")]);
  if (r.filter(x => x.status === "fulfilled").length !== 1) throw new Error(JSON.stringify(r));
});

test("codes: only for an own meetup, not overwritten while alive, not listable, no long life", async () => {
  await given(); const until = Date.now() + HOUR;
  await no(set(at(thief, `codes/${CODE}`), { m: M, until })); await no(set(at(host, "codes/ABCD2340"), { m: M, until })); await no(set(at(host, `codes/${CODE}`), { m: M, until: Date.now() + 9 * HOUR }));
  await yes(set(at(host, `codes/${CODE}`), { m: M, until })); await no(set(at(host, `codes/${CODE}`), { m: M, until })); await no(get(at(guest, "codes"))); await no(get(at(nobody, `codes/${CODE}`)));
  await no(remove(at(guest, `codes/${CODE}`))); await yes(remove(at(host, `codes/${CODE}`)));
});

test("E20 a venue is confirmed only when both like it, once, with the liked coordinate", async () => {
  const v = `meetups/${M}/venue`;
  await given({ likes: { host: { n1: cafe, n2: park }, guest: { n1: cafe } } });
  await no(set(at(host, v), { id: "n2", ...park })); await no(set(at(host, v), { id: "n1", ...cafe, lat: 13.08269 })); await no(set(at(thief, v), { id: "n1", ...cafe }));
  const r = await Promise.allSettled([set(at(host, v), { id: "n1", ...cafe }), set(at(guest, v), { id: "n1", ...cafe })]);
  if (r.filter(x => x.status === "fulfilled").length !== 1) throw new Error(JSON.stringify(r));
  const s = (await get(at(guest, v))).val(); if (s.lat !== 13.08268 || s.lon !== 80.270718) throw new Error(JSON.stringify(s));
});

test("R6 reopen before travel, not after", async () => {
  await given(agreed); await yes(remove(at(guest, `meetups/${M}/venue`)));
  await given(riding); await no(remove(at(guest, `meetups/${M}/venue`))); await no(set(at(guest, `meetups/${M}/venue`), { id: "n1", ...cafe }));
});

test("positions need an agreed venue, a started trip, server time and the active phone", async () => {
  const p = `live/${M}/host`;
  await given(); await no(set(at(host, p), pos("host")));
  await given(agreed); await no(set(at(host, p), pos("host")));
  await given({ ...agreed, people: { host: person("host", { trip: "STOPPED" }), guest: person("guest") } }); await no(set(at(host, p), pos("host")));
  await given(riding); await no(set(at(host, p), pos("host", { d: "device-other" }))); await no(set(at(host, p), pos("host", { at: Date.now() - 60e3 }))); await no(set(at(host, p), pos("host", { lat: 91 }))); await no(set(at(host, p), pos("host", { phone: "9" }))); await yes(set(at(host, p), pos("host")));
});

test("E25 after the end nothing can be read; one extension gives an hour", async () => {
  const old = Date.now() - 3 * HOUR - 1000; const live = { host: { lat: 1, lon: 1, at: 1, d: "x" } };
  await given({ ...riding, created: old }, live); for (const p of [`meetups/${M}`, `live/${M}`]) await no(get(at(guest, p))); await no(set(at(host, `live/${M}/host`), pos("host"))); await no(set(at(host, `meetups/${M}/extended`), true));
  await given({ ...riding, created: old, extended: true }, live); await yes(get(at(guest, `live/${M}`))); await yes(set(at(host, `live/${M}/host`), pos("host")));
  await given({ ...riding, created: old - HOUR, extended: true }, live); await no(get(at(guest, `live/${M}`)));
  await given(riding); await yes(set(at(guest, `meetups/${M}/extended`), true)); await no(set(at(host, `meetups/${M}/extended`), true)); await no(remove(at(host, `meetups/${M}/extended`)));
});

test("E13 closing ends live reading at once; own data can still be deleted", async () => {
  await given(riding, { host: { lat: 1, lon: 1, at: 1, d: "x" }, guest: { lat: 1, lon: 1, at: 1, d: "x" } });
  await no(set(at(guest, `meetups/${M}/closed`), { by: "guest", why: "cancelled" })); await no(set(at(guest, `meetups/${M}/closed`), { by: "host", why: "left" })); await yes(set(at(guest, `meetups/${M}/closed`), { by: "guest", why: "left" }));
  await no(get(at(host, `live/${M}`))); await yes(get(at(host, `meetups/${M}/closed`))); await no(set(at(host, `live/${M}/host`), pos("host"))); await no(remove(at(host, `meetups/${M}/closed`)));
  await yes(remove(at(host, `live/${M}/host`))); await yes(remove(at(guest, `live/${M}/guest`))); await yes(remove(at(guest, `meetups/${M}/people/guest`))); await yes(remove(at(guest, `meetups/${M}/likes/guest`))); await yes(remove(at(host, `meetups/${M}`)));
});

test("R10 own data can be deleted after the end too", async () => {
  await given({ ...riding, created: Date.now() - 9 * HOUR }, { guest: { lat: 1, lon: 1, at: 1, d: "x" } });
  await yes(remove(at(guest, `live/${M}/guest`))); await yes(remove(at(guest, `meetups/${M}/people/guest`))); await yes(remove(at(host, `meetups/${M}`)));
});

test("arrival uses the server's clock", async () => {
  await given(riding); const p = `meetups/${M}/people/host`;
  await no(update(at(host, p), { trip: "ARRIVED", arrivedAt: Date.now() - HOUR })); await yes(update(at(host, p), { trip: "ARRIVED", arrivedAt: serverTimestamp() })); await no(update(at(host, p), { trip: "FLYING" }));
});
