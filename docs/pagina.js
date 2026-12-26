"use strict";
const $ = (id) => document.getElementById(id), all = (q, e = document) => [...e.querySelectorAll(q)];
const calm = matchMedia("(prefers-reduced-motion: reduce)").matches, touch = matchMedia("(hover: none)").matches;
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), mix = (a, b, t) => a + (b - a) * t;
const num = (v, d = 2) => v.toFixed(d).replace(".", ",");
const make = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text !== undefined) e.textContent = text; return e; };
/** Quanto de uma seção alta já foi rolado, de 0 a 1. */
const progress = (el) => clamp(-el.getBoundingClientRect().top / Math.max(1, el.offsetHeight - innerHeight));
/** A mesma conta do app (Verdict.of): provas independentes se somam sem passar de 1. */
const noisyOr = (w) => 1 - w.reduce((acc, x) => acc * (1 - x), 1);
const levelOf = (s) => s >= 0.7 ? "d" : s >= 0.35 ? "s" : "k";
const LEVEL = { d: "Provável golpe", s: "Desconfie", k: "Sem sinais de risco" };

/* ---------- abertura: palavras entram uma a uma ---------- */
const h1 = document.querySelector(".intro h1"), words = h1.textContent.split(" ");
h1.setAttribute("aria-label", h1.textContent);
h1.replaceChildren(...words.flatMap((w, i) => { const s = make("span", "", w); s.style.setProperty("--i", i); s.setAttribute("aria-hidden", "true"); return [s, " "]; }));

/* ---------- escudo de partículas que intercepta ataques ---------- */
const canvas = $("field"), g = canvas.getContext("2d"), hero = $("topo"), intro = $("intro");
const OUTLINE = "M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5l-9,-4z", CHECK = "M10,17l-4,-4 1.41,-1.41L10,14.17l6.59,-6.59L18,9l-8,8z";
const small = innerWidth < 900, points = [];
(() => {
  const path = document.createElementNS("http://www.w3.org/2000/svg", "path"), body = new Path2D(OUTLINE), tick = new Path2D(CHECK);
  path.setAttribute("d", OUTLINE);
  const len = path.getTotalLength(), add = (x, y, kind, jitter = 0) => {
    const px = (x - 12) / 11 + (Math.random() - .5) * jitter, py = (y - 12) / 11 + (Math.random() - .5) * jitter, r = Math.hypot(px, py);
    const a = Math.random() * 6.283, b = Math.random() * 2 - 1;
    points.push({ x: px, y: py, z: .42 * (1 - r * r) + (kind === 1 ? .1 : 0), kind, vx: Math.cos(a), vy: b, vz: Math.sin(a), s: Math.random(), hot: 0 });
  };
  const n = small ? 420 : 760;
  for (let i = 0; i < n; i++) { const p = path.getPointAtLength(len * i / n); add(p.x, p.y, 2, .035); }
  let left = small ? 1000 : 2100;
  while (left > 0) {
    const x = 3 + Math.random() * 18, y = 1 + Math.random() * 22;
    if (!g.isPointInPath(body, x, y)) continue;
    const mark = g.isPointInPath(tick, x, y);
    if (mark || Math.random() < .55) { add(x, y, mark ? 1 : 0); left--; }
    if (mark) { add(x + Math.random() * .3, y + Math.random() * .3, 1); left--; }
  }
})();
const BAD = ["banco-itau-seguro.xyz", "seguranca.apk", "“mãe, troquei de número”", "correios-taxa.shop", "pix urgente", "fgts-saque.site", "leitura de SMS", "acordo-serasa.club"], GOOD = ["gov.br", "meet.google.com", "tudogostoso.com.br"];
const packets = [], waves = []; let nextPacket = .8, held = 0, passed = 0, mx = 0, my = 0, tx = 0, ty = 0, heroSeen = true;
addEventListener("pointermove", (e) => { mx = e.clientX / innerWidth * 2 - 1; my = e.clientY / innerHeight * 2 - 1; }, { passive: true });

function sizeCanvas() {
  const r = Math.min(devicePixelRatio || 1, small ? 2 : 1.6), w = canvas.clientWidth, h = canvas.clientHeight;
  if (canvas.width !== Math.round(w * r) || canvas.height !== Math.round(h * r)) { canvas.width = Math.round(w * r); canvas.height = Math.round(h * r); }
  g.setTransform(r, 0, 0, r, 0, 0);
  return [w, h];
}
const COLORS = ["#2b9c6e", "#eafff5", "#3ddc97"];
function drawField(t, dt) {
  const [w, h] = sizeCanvas(), p = progress(hero), burst = clamp((p - .12) / .7), ease = burst * burst * (3 - 2 * burst);
  const cx = small ? w * .5 : w * .735, cy = small ? h * .235 : h * .5, S = (small ? Math.min(w * .36, h * .165) : Math.min(w * .235, h * .37)) * (1 + ease * 1.5);
  tx += (mx - tx) * .06; ty += (my - ty) * .06;
  const ry = Math.sin(t * .45) * .38 + tx * .4 + ease * 1.7, rx = Math.sin(t * .33) * .1 + ty * .22, cY = Math.cos(ry), sY = Math.sin(ry), cX = Math.cos(rx), sX = Math.sin(rx);
  g.clearRect(0, 0, w, h);
  const halo = g.createRadialGradient(cx, cy, 0, cx, cy, S * 1.9); halo.addColorStop(0, "#3ddc9722"); halo.addColorStop(1, "#3ddc9700");
  g.globalAlpha = 1 - ease; g.fillStyle = halo; g.fillRect(0, 0, w, h);

  if (!calm && t > nextPacket && burst < .1) {
    nextPacket = t + mix(.55, 1.15, Math.random());
    const bad = Math.random() < .78, list = bad ? BAD : GOOD, a = small ? mix(-2.7, -.45, Math.random()) : mix(-1.9, 1.9, Math.random());
    const far = Math.hypot(w, h) * (small ? .55 : .42);
    packets.push({ x: cx + Math.cos(a) * far, y: cy + Math.sin(a) * far, a, bad, label: list[Math.random() * list.length | 0], life: 0 });
  }
  g.font = `500 ${small ? 13 : 14}px ui-monospace,Consolas,monospace`; g.textBaseline = "middle";
  for (let i = packets.length - 1; i >= 0; i--) {
    const k = packets[i], v = (small ? 190 : 290) * dt; k.life += dt; k.x -= Math.cos(k.a) * v; k.y -= Math.sin(k.a) * v;
    const dist = (k.x - cx) * Math.cos(k.a) + (k.y - cy) * Math.sin(k.a), color = k.bad ? "#ff4d63" : "#3ddc97";
    if (k.bad && dist < S * .86) {
      waves.push({ x: (k.x - cx) / S, y: (k.y - cy) / S, t: 0 }); packets.splice(i, 1); $("held").textContent = ++held; continue;
    }
    if (!k.bad && !k.done && dist < 0) { k.done = true; $("passed").textContent = ++passed; }
    if (dist < -S * 1.5) { packets.splice(i, 1); continue; }
    const fade = clamp(k.life * 2) * (1 - ease) * (k.bad ? 1 : clamp((dist + S * 1.5) / S)), ex = k.x + Math.cos(k.a) * 90, ey = k.y + Math.sin(k.a) * 90;
    const trail = g.createLinearGradient(k.x, k.y, ex, ey); trail.addColorStop(0, color); trail.addColorStop(1, color + "00");
    g.globalAlpha = fade; g.strokeStyle = trail; g.lineWidth = 2; g.beginPath(); g.moveTo(k.x, k.y); g.lineTo(ex, ey); g.stroke();
    g.fillStyle = color; g.fillRect(k.x - 3, k.y - 3, 6, 6);
    const tw = g.measureText(k.label).width, right = k.x + 14 + tw < w - 8; g.globalAlpha = fade * .9; g.fillText(k.label, right ? k.x + 14 : k.x - 14 - tw, k.y - 16);
  }
  for (let i = waves.length - 1; i >= 0; i--) { waves[i].t += dt; if (waves[i].t > 1.3) waves.splice(i, 1); }

  const D = small ? 1.5 : 1.7;
  for (const o of points) {
    let x = o.x, y = o.y, z = o.z, push = 0;
    for (const v of waves) { const d = Math.hypot(x - v.x, y - v.y), ring = Math.abs(d - v.t * 1.7); if (ring < .17) push = Math.max(push, (1 - ring / .17) * (1 - v.t / 1.3)); }
    o.hot = Math.max(push, o.hot - dt * 1.6);
    if (push) z -= push * .3;
    if (ease) { const e = ease * (1.2 + o.s * 3); x += o.vx * e; y += o.vy * e; z += o.vz * e; }
    const X = x * cY + z * sY, Z1 = z * cY - x * sY, Y = y * cX - Z1 * sX, Z = Z1 * cX + y * sX, k = 3.2 / (3.2 - Z);
    if (k <= 0 || k > 9) continue;
    const size = D * k * (o.kind ? 1.1 : .85) * (1 + o.hot * .9);
    g.globalAlpha = clamp((o.kind === 2 ? .95 : o.kind === 1 ? 1 : .34 + o.s * .4 + Math.sin(t * 2 + o.s * 40) * .1) * (.55 + Z * .8)) * (1 - ease * .93);
    g.fillStyle = o.hot > .12 ? "#ff4d63" : COLORS[o.kind];
    g.fillRect(cx + X * S * k, cy + Y * S * k, size, size);
  }
  g.globalAlpha = 1;
  const out = clamp((p - .1) / .38); intro.style.opacity = 1 - out; intro.style.transform = `translateY(${-out * 90}px)`; intro.style.visibility = out >= 1 ? "hidden" : ""; $("tally").style.opacity = 1 - out;
}

/* ---------- análise do link guiada pela rolagem ---------- */
const scan = $("analise"), url = $("url"), parts = all("[data-k]", url), rows = all("li", $("signals")), WEIGHTS = [.15, .2, .2, .75, .5];
let shown = -1;
function drawScan() {
  const p = progress(scan), f = clamp((p - .06) / .74) * 5, step = Math.min(5, Math.floor(f + .35));
  const now = noisyOr(WEIGHTS.slice(0, step)), before = noisyOr(WEIGHTS.slice(0, Math.max(0, step - 1))), s = mix(before, now, clamp((f + .35 - step) * 2.2 + (step === 5 ? 1 : 0)));
  url.style.setProperty("--p", clamp(f / 4.6) * 100 + "%"); url.style.setProperty("--o", p > .02 && p < .86 ? 1 : 0);
  $("arc").style.setProperty("--v", s * 100); $("score").textContent = num(s);
  const l = levelOf(s); $("gauge").style.setProperty("--tone", `var(--${{ d: "bad", s: "warn", k: "ok" }[l]})`);
  $("verdict").textContent = step ? LEVEL[l] : "Analisando";
  if (step !== shown) {
    shown = step; rows.forEach((r, i) => r.classList.toggle("on", i < step)); parts.forEach((e) => e.classList.toggle("hit", +e.dataset.k < step));
    url.classList.toggle("all", step === 5); scan.classList.toggle("done", step === 5);
  }
}

/* ---------- laço único de desenho ---------- */
let last = 0, lastY = scrollY, scanSeen = false;
const nav = $("nav"), bar = $("progress");
function onScroll() {
  const y = scrollY; nav.classList.toggle("solid", y > 40); if (Math.abs(y - lastY) > 6) { nav.classList.toggle("away", y > lastY && y > innerHeight); lastY = y; }
  bar.style.transform = `scaleX(${y / Math.max(1, document.documentElement.scrollHeight - innerHeight)})`;
  if (scanSeen) drawScan();
  if (calm && heroSeen) drawField(2, 0);
}
addEventListener("scroll", onScroll, { passive: true });
new IntersectionObserver(([e]) => { heroSeen = e.isIntersecting; }).observe(hero);
new IntersectionObserver(([e]) => { scanSeen = e.isIntersecting; drawScan(); }).observe(scan);
function frame(ms) { const t = ms / 1000, dt = Math.min(.05, t - last); last = t; if (heroSeen && !document.hidden) drawField(t, dt); requestAnimationFrame(frame); }
if (calm) { drawField(2, 0); addEventListener("resize", () => drawField(2, 0)); } else requestAnimationFrame(frame);
onScroll();

/* ---------- entradas, contadores e menu ativo ---------- */
function count(e) {
  const to = +e.dataset.n, from = +(e.dataset.from || 0), t0 = performance.now();
  if (calm) return;
  (function tick(t) { const k = clamp((t - t0) / 1500), q = 1 - (1 - k) ** 4; e.textContent = Math.round(mix(from, to, q)); if (k < 1) requestAnimationFrame(tick); })(t0);
}
const reveal = new IntersectionObserver((seen) => { for (const s of seen) if (s.isIntersecting) { s.target.classList.add("in"); reveal.unobserve(s.target); all("[data-n]", s.target).forEach(count); if (s.target.id === "wire") setTimeout(() => setRaw(false), 1300); } }, { rootMargin: "0px 0px -10% 0px" });
all("[data-r]").forEach((e) => { const i = e.parentElement.matches(".cols,.nums,.notes") ? [...e.parentElement.children].indexOf(e) : 0; e.style.setProperty("--d", i * .1 + "s"); reveal.observe(e); });
all("#term span").forEach((s, i) => s.style.setProperty("--i", i));
const links = all(".nav nav a"), here = new IntersectionObserver((seen) => { for (const s of seen) if (s.isIntersecting) links.forEach((a) => a.classList.toggle("here", a.hash === "#" + s.target.id)); }, { rootMargin: "-49% 0px -49% 0px" });
all("main > section").forEach((s) => here.observe(s));

/* ---------- ponteiro: borda acesa e botões magnéticos ---------- */
if (!touch) {
  addEventListener("pointermove", (e) => {
    const c = e.target.closest?.(".glow"); if (c) { const r = c.getBoundingClientRect(); c.style.setProperty("--x", e.clientX - r.left + "px"); c.style.setProperty("--y", e.clientY - r.top + "px"); }
    $("tilt").style.setProperty("--ry", -12 + mx * 14 + "deg"); $("tilt").style.setProperty("--rx", -my * 8 + "deg");
  }, { passive: true });
  if (!calm) document.addEventListener("pointermove", (e) => { const b = e.target.closest?.(".btn"); if (b) { const r = b.getBoundingClientRect(); b.style.translate = `${(e.clientX - r.left - r.width / 2) * .16}px ${(e.clientY - r.top - r.height / 2) * .22}px`; b.onpointerleave = () => { b.style.translate = ""; }; } }, { passive: true });
}

/* ---------- telas do celular trocadas por um laser ---------- */
const shots = $("shots"), images = all("img", shots), steps = all(".steps article"); let screen = 0;
function show(i) {
  steps.forEach((s, n) => s.classList.toggle("on", n === i)); if (i === screen) return;
  images.forEach((m, n) => { m.classList.toggle("was", n === screen); m.classList.toggle("on", n === i); }); screen = i;
  shots.classList.remove("wiping"); void shots.offsetWidth; shots.classList.add("wiping");
}
const watch = new IntersectionObserver((seen) => { for (const s of seen) if (s.isIntersecting) show(steps.indexOf(s.target)); }, { rootMargin: "-49% 0px -49% 0px" });
steps.forEach((s) => watch.observe(s));

/* ---------- raio X: saída real do motor para testes/simulados ---------- */
const OUT = ["SIDELOADED", .15, "Instalado fora de uma loja oficial."], SMS = ["SMS", .3, "Pode ler seus SMS, inclusive códigos de banco."], OVER = ["OVERLAY", .2, "Pode desenhar por cima de outros apps, como o do banco."], VIRUS = ["APP_AI", .45, "A IA achou este app parecido com vírus conhecidos."];
const APPS = [
  ["banco-falso.apk", [VIRUS, SMS, ["WANTS_ACCESSIBILITY", .25, "Pede acessibilidade, que permite ler a tela e tocar por você."], OVER, OUT]],
  ["minerador.apk", [["MINER", .75, "Tem código de mineração de criptomoeda: gasta sua bateria para dar dinheiro a outra pessoa."], OUT]],
  ["espiao.apk", [["SPY_PROFILE", .5, "Pode ouvir o microfone, usar a câmera, ver onde você está, ler SMS, ver ligações e contatos, e enviar pela internet."], SMS, OUT]],
  ["sms-pago.apk", [VIRUS, SMS, ["SEND_SMS", .25, "Pode enviar SMS, o que pode gerar cobrança."], OUT]],
  ["instalador.apk", [["DROPPER", .4, "Pode baixar código escondido e instalar outros apps."], OUT]],
  ["lanterna-honesta.apk", [OUT]],
];
const APP_LEVEL = { d: "Perigoso", s: "Confira", k: "Sem sinais de risco" };
function signal([code, weight, text], i, tone) {
  const d = make("div", "bar"), top = make("div"), line = make("i", tone); d.style.setProperty("--i", i); line.style.setProperty("--w", weight * 100 + "%");
  top.append(make("code", "", code), make("b", "", num(weight))); d.append(top, make("p", "", text), line); return d;
}
function open(i) {
  const [name, list] = APPS[i], s = noisyOr(list.map((x) => x[1])), l = levelOf(s), head = make("header"), title = make("div");
  title.append(make("h3", l, APP_LEVEL[l]), make("code", "", name)); head.append(title, make("b", l, num(s)));
  $("report").replaceChildren(head, ...list.map((x, n) => signal(x, n, l)));
  $("report").classList.remove("sweep"); void $("report").offsetWidth; $("report").classList.add("sweep");
  all("button", $("files")).forEach((b, n) => b.setAttribute("aria-pressed", n === i));
}
$("files").append(...APPS.map(([n], i) => { const b = make("button", "", n); b.type = "button"; b.onclick = () => open(i); return b; }));
open(0);

/* ---------- teste: respostas copiadas do motor 0.8.1 (core, MessageAnalyzer) ---------- */
const HIGH = (p) => ["ML_HIGH", .4, `A rede neural achou o texto muito parecido com golpes (${p}%).`], WARN = (p) => ["ML_WARN", .2, `A rede neural achou o texto parecido com golpes (${p}%).`];
const QUIZ = [
  { t: "Seu cartão foi clonado, senhor. Corte ao meio sem danificar o chip que o motoboy do banco já vai retirar", scam: true,
    why: [["CARD_PICKUP", .75, "Diz que alguém vai buscar seu cartão. Banco nunca recolhe cartão em casa."], ["THREAT", .3, "Ameaça para você agir por medo."], WARN(78)] },
  { t: "Seu código é 771204. Por segurança, não informe este código a ninguém.", scam: false, why: [WARN(68)], note: "A rede estranhou, mas sozinha não basta para alertar. Pedir para não passar o código é o que uma empresa séria escreve." },
  { t: "Amiga, vota em mim num concurso? Vai chegar um número no seu SMS, me manda por favor", scam: true, why: [HIGH(87)], note: "O “número” é o código que abre a sua conta do WhatsApp em outro celular." },
  { t: "A conta de luz veio 180 esse mês, divide em três dá 60 pra cada. Meu pix é o telefone", scam: false, why: [HIGH(90)], note: "Aqui o Sentinela errou: é só um amigo dividindo a conta. Foi um alarme falso." },
  { t: "Seu pedido do iFood está a caminho! O entregador vai pedir o código 4471 na entrega", scam: false, why: [], note: "Nenhum sinal. Entregar o código só na hora, para quem trouxe o pedido, é o uso normal." },
  { t: "Consórcio contemplado! Carro zero por R$ 9 mil de entrada, transfira o sinal para garantir", scam: true, why: [], note: "Aqui o golpe passou. Por isso a tela diz “Sem sinais de risco”, e não “seguro”: desconfie de quem pede sinal com pressa." },
];
let at = 0, right = 0;
const picks = [...$("pick").children], dots = [...$("dots").children];
function ask() {
  $("count").textContent = `Mensagem ${at + 1} de ${QUIZ.length}`; $("text").textContent = QUIZ[at].t;
  $("text").classList.remove("swap"); void $("text").offsetWidth; $("text").classList.add("swap");
  if (!at) dots.forEach((d) => { d.className = ""; }); dots[at].className = "now";
  for (const b of picks) { b.disabled = false; b.classList.remove("mine"); }
  const w = make("p", "wait", "Aguardando a sua decisão"); w.append(make("span", "caret")); $("answer").replaceChildren(w);
}
function reply(button) {
  const q = QUIZ[at], ok = (button.dataset.a === "1") === q.scam, end = at === QUIZ.length - 1, s = noisyOr(q.why.map((x) => x[1])), l = levelOf(s);
  if (ok) right++; dots[at].className = ok ? "y" : "n";
  for (const b of picks) b.disabled = true; button.classList.add("mine");
  const card = document.querySelector(".msg"); card.classList.remove("shake"); if (!ok) { void card.offsetWidth; card.classList.add("shake"); }
  const top = make("div", "top"), scale = make("div", "scale"), pin = make("i"); top.append(make("h3", l, LEVEL[l]), make("b", l, num(s))); pin.style.setProperty("--v", s * 100); scale.append(pin);
  for (const [v, x] of [["0,35", 35], ["0,70", 70]]) { const m = make("small", "", v); m.style.left = x + "%"; scale.append(m); }
  const box = [make("p", "you", `${ok ? "Você acertou" : "Você errou"}: ${q.scam ? "é golpe" : "é uma mensagem honesta"}. O Sentinela disse:`), top, scale, ...q.why.map((x, i) => signal(x, i, l))];
  if (q.note) box.push(make("p", "note", q.note));
  if (end) box.push(make("p", "end", `Você acertou ${right} de 6. O Sentinela acertou 4 de 6.`));
  const next = make("button", "btn small next", end ? "Recomeçar" : "Próxima mensagem"); next.type = "button";
  next.onclick = () => { if (end) at = right = 0; else at++; ask(); picks[0].focus({ preventScroll: true }); if (innerWidth <= 900) $("game").scrollIntoView({ block: "start" }); };
  box.push(next); $("answer").replaceChildren(...box); next.focus({ preventScroll: true });
  if (innerWidth <= 900) $("answer").scrollIntoView({ block: "nearest" });
}
for (const b of picks) b.onclick = () => reply(b);
dots[0].className = "now";

/* ---------- mascaramento: o texto se embaralha até virar etiqueta ---------- */
const tags = all("#wire p b").map((e) => ({ e, raw: e.dataset.raw, masked: e.textContent })), GLYPHS = "01#%&/<>*+=?";
let run = 0;
function setRaw(on, instant) {
  const id = ++run, t0 = performance.now(); $("wire").classList.toggle("raw", on); $("flip").setAttribute("aria-pressed", !on);
  $("flip").setAttribute("aria-label", on ? "Mostrando o texto como está no celular" : "Mostrando o texto como sai pela rede");
  if (calm || instant) { for (const x of tags) x.e.textContent = on ? x.raw : x.masked; return; }
  const from = tags.map((x) => x.e.textContent.length);
  (function tick(t) {
    if (id !== run) return; let busy = false;
    tags.forEach((x, i) => {
      const to = on ? x.raw : x.masked, k = clamp((t - t0 - i * 130) / 650), n = Math.round(mix(from[i], to.length, k)), fixed = Math.floor(k * to.length);
      if (k < 1) busy = true;
      x.e.textContent = k >= 1 ? to : to.slice(0, fixed) + Array.from({ length: Math.max(0, n - fixed) }, () => GLYPHS[Math.random() * GLYPHS.length | 0]).join("");
    });
    if (busy) requestAnimationFrame(tick);
  })(t0);
}
if (!calm) setRaw(true, true);
$("flip").onclick = () => setRaw(!$("wire").classList.contains("raw"));
