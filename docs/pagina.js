"use strict";
const $ = (id) => document.getElementById(id);

/* ---------- celular da abertura: o link é tocado e o alerta sobe ---------- */
const phone = $("phone");
let timer = 0;
function hold(on) {
  clearTimeout(timer);
  const inside = phone.contains(document.activeElement);
  phone.classList.toggle("held", on);
  $("open").tabIndex = on ? -1 : 0;
  if (inside) $(on ? "again" : "open").focus({ preventScroll: true });
}
$("open").onclick = () => hold(true);
$("again").onclick = () => hold(false);
timer = setTimeout(() => hold(true), 4000);

/* ---------- teste: respostas copiadas do motor 0.8.1 (core, MessageAnalyzer) ---------- */
const LEVEL = { d: "Provável golpe", s: "Desconfie", k: "Sem sinais de risco" };
const QUIZ = [
  { t: "Seu cartão foi clonado, senhor. Corte ao meio sem danificar o chip que o motoboy do banco já vai retirar", scam: true, level: "d",
    why: ["Diz que alguém vai buscar seu cartão. Banco nunca recolhe cartão em casa.", "Ameaça com bloqueio, multa ou processo para você agir por medo.", "A rede neural achou o texto parecido com mensagens de golpe (78%)."] },
  { t: "Seu código é 771204. Por segurança, não informe este código a ninguém.", scam: false, level: "k", why: [],
    note: "A rede neural estranhou o texto (68%), mas sozinha ela não basta: o aviso para não passar o código é justamente o que uma empresa séria escreve." },
  { t: "Amiga, vota em mim num concurso? Vai chegar um número no seu SMS, me manda por favor", scam: true, level: "s",
    why: ["A rede neural achou o texto muito parecido com mensagens de golpe (87%)."], note: "O “número” é o código que abre a sua conta do WhatsApp em outro celular." },
  { t: "A conta de luz veio 180 esse mês, divide em três dá 60 pra cada. Meu pix é o telefone", scam: false, level: "s",
    why: ["A rede neural achou o texto muito parecido com mensagens de golpe (90%)."], note: "Aqui o Sentinela errou: é só um amigo dividindo a conta. Foi um alarme falso." },
  { t: "Seu pedido do iFood está a caminho! O entregador vai pedir o código 4471 na entrega", scam: false, level: "k", why: [],
    note: "Ele não achou nada suspeito. Entregar o código só na hora, para quem trouxe o pedido, é o uso normal." },
  { t: "Consórcio contemplado! Carro zero por R$ 9 mil de entrada, transfira o sinal para garantir", scam: true, level: "k", why: [],
    note: "Aqui o golpe passou. Por isso a tela diz “Sem sinais de risco”, e não “seguro”: desconfie de quem pede sinal com pressa." },
];
let at = 0, right = 0;
const make = (tag, text, cls) => { const e = document.createElement(tag); e.textContent = text; if (cls) e.className = cls; return e; };
const picks = [...$("pick").children];

function ask() {
  const q = QUIZ[at];
  $("count").textContent = `Mensagem ${at + 1} de ${QUIZ.length}`;
  $("text").textContent = q.t;
  for (const b of picks) { b.disabled = false; b.classList.remove("mine"); }
  $("answer").replaceChildren(make("p", "A resposta aparece aqui.", "wait"));
}
function reply(button) {
  const q = QUIZ[at], ok = (button.dataset.a === "1") === q.scam, last = at === QUIZ.length - 1;
  if (ok) right++;
  for (const b of picks) b.disabled = true;
  button.classList.add("mine");
  const box = [make("p", `${ok ? "Você acertou" : "Você errou"}: ${q.scam ? "é golpe" : "é uma mensagem honesta"}.`, "you"), make("h3", `O Sentinela disse: ${LEVEL[q.level]}`, q.level)];
  if (q.why.length) { const ul = document.createElement("ul"); q.why.forEach((w) => ul.append(make("li", w))); box.push(ul); }
  if (q.note) box.push(make("p", q.note, "note"));
  if (last) box.push(make("p", `Você acertou ${right} de ${QUIZ.length}. O Sentinela acertou 4 de 6.`, "you note"));
  const next = make("button", last ? "Recomeçar" : "Próxima mensagem", "next");
  next.type = "button";
  next.onclick = () => { if (last) at = right = 0; else at++; ask(); picks[0].focus({ preventScroll: true }); if (innerWidth <= 860) $("game").scrollIntoView({ block: "start" }); };
  box.push(next);
  $("answer").replaceChildren(...box);
  next.focus({ preventScroll: true });
  if (innerWidth <= 860) $("answer").scrollIntoView({ block: "nearest" });
}
for (const b of picks) b.onclick = () => reply(b);

/* ---------- telas que acompanham o texto ---------- */
const shots = [...$("shots").children], steps = [...document.querySelectorAll(".steps article")];
const watch = new IntersectionObserver((seen) => {
  for (const s of seen) if (s.isIntersecting) shots.forEach((img, i) => img.classList.toggle("on", i === steps.indexOf(s.target)));
}, { rootMargin: "-49% 0px -49% 0px" });
steps.forEach((s) => watch.observe(s));
