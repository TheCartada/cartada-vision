// Testes sem rede: SQLite do próprio Node no lugar do D1 e um fetch falso.
import assert from "node:assert/strict";
import { createHmac, generateKeyPairSync, verify } from "node:crypto";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { beforeEach, test } from "node:test";
import worker from "../src/index.js";

const schema = readFileSync(new URL("../schema.sql", import.meta.url), "utf8");
const { privateKey, publicKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });

function fakeD1() {
  const db = new DatabaseSync(":memory:");
  db.exec(schema);
  return {
    prepare(sql) {
      let params = [];
      // O D1 usa ?1, ?2; o node:sqlite recebe isso como parâmetros nomeados.
      const text = sql.replace(/\?(\d+)/g, "$p$1");
      const run = (method) => {
        const named = {};
        params.forEach((value, i) => {
          if (text.includes(`$p${i + 1}`)) named[`$p${i + 1}`] = value;
        });
        return db.prepare(text)[method](...(Object.keys(named).length ? [named] : []));
      };
      const statement = {
        bind(...values) {
          params = values;
          return statement;
        },
        async first() {
          const row = run("get");
          return row ? { ...row } : null;
        },
        async all() {
          return { results: run("all").map((row) => ({ ...row })) };
        },
        async run() {
          return { meta: { changes: Number(run("run").changes) } };
        },
      };
      return statement;
    },
  };
}

const sha = (letter) => letter.repeat(40);
const apiCommit = (letter, date) => ({
  sha: sha(letter),
  html_url: `https://github.com/Decartada/app/commit/${sha(letter)}`,
  author: { login: "dev" },
  commit: { message: `commit ${letter}`, author: { name: "Dev", date }, committer: { date } },
});

let env;
let calls;
let groqStatus;
let pending;
let gistBody;
let fcmStatus;

beforeEach(() => {
  calls = [];
  pending = [];
  groqStatus = 200;
  fcmStatus = 200;
  gistBody = {
    updated_at: "2026-12-09T17:30:00-03:00",
    items: [{ id: "804087" }, { id: "804005" }],
  };
  env = {
    DB: fakeD1(),
    APP_KEY: "chave",
    GITHUB_ORG: "Decartada",
    GITHUB_TOKEN: "t",
    GITHUB_WEBHOOK_SECRET: "segredo",
    GROQ_API_KEY: "g",
    AUTO_SUMMARY: "true",
    FCM_SERVICE_ACCOUNT: JSON.stringify({
      project_id: "mural",
      client_email: "bot@mural.iam.gserviceaccount.com",
      private_key: privateKey.export({ type: "pkcs8", format: "pem" }),
    }),
  };
  env.FIREBASE_SERVICE_ACCOUNT = env.FCM_SERVICE_ACCOUNT;

  globalThis.fetch = async (input, init = {}) => {
    const url = new URL(input);
    calls.push({ url: url.href, body: init.body });
    const reply = (data, status = 200) => new Response(JSON.stringify(data), { status });

    if (url.host === "api.groq.com") {
      return reply({ choices: [{ message: { content: "Resumo da mudança." } }] }, groqStatus);
    }
    if (url.host === "oauth2.googleapis.com") return reply({ access_token: "tok", expires_in: 3600 });
    if (url.host === "fcm.googleapis.com") return reply({ name: "ok" }, fcmStatus);
    if (url.host === "gist.githubusercontent.com") return reply(gistBody);
    if (url.pathname === "/orgs/Decartada/repos") {
      return reply([
        { name: "app", default_branch: "main" },
        { name: "vazio", default_branch: "main" },
      ]);
    }
    if (url.pathname === "/repos/Decartada/vazio/commits") return reply({ message: "empty" }, 409);
    if (url.pathname === "/repos/Decartada/app/commits") {
      return reply([apiCommit("b", "2026-12-02T10:00:00Z"), apiCommit("a", "2026-12-01T10:00:00Z")]);
    }
    if (url.pathname.startsWith("/repos/Decartada/app/commits/")) {
      return reply({
        commit: { message: "troca config" },
        files: [
          { filename: ".env", status: "modified", additions: 1, deletions: 0, patch: "+DB=hunter2hunter2" },
          {
            filename: "src/a.js",
            status: "modified",
            additions: 2,
            deletions: 0,
            patch: `+const apiKey = "abcdef123456";\n+const t = "ghp_${"x".repeat(36)}";`,
          },
        ],
      });
    }
    return reply({ message: "not found" }, 404);
  };
});

async function call(path, { method = "GET", body, key = "chave", headers = {} } = {}) {
  const request = new Request(`https://mural.test${path}`, {
    method,
    body,
    headers: { authorization: `Bearer ${key}`, ...headers },
  });
  const res = await worker.fetch(request, env, { waitUntil: (p) => pending.push(p) });
  return { status: res.status, data: await res.json() };
}

function push(overrides = {}, secret = "segredo") {
  const body = JSON.stringify({
    ref: "refs/heads/main",
    repository: { name: "app", owner: { login: "Decartada" } },
    pusher: { name: "amigo" },
    commits: ["c", "d"].map((letter, i) => ({
      id: sha(letter),
      distinct: true,
      message: `feat ${letter}`,
      timestamp: `2026-12-03T1${i}:00:00-03:00`,
      url: `https://github.com/Decartada/app/commit/${sha(letter)}`,
      author: { name: "Amigo", username: "amigo" },
    })),
    ...overrides,
  });
  const signature = `sha256=${createHmac("sha256", secret).update(body).digest("hex")}`;
  return call("/webhook", {
    method: "POST",
    body,
    headers: { "x-hub-signature-256": signature, "x-github-event": "push" },
  });
}

const to = (host) => calls.filter((c) => new URL(c.url).host === host);

async function cron() {
  const jobs = [];
  await worker.scheduled({ cron: "0 */3 * * *" }, env, { waitUntil: (p) => jobs.push(p) });
  await Promise.all(jobs);
}

test("API exige a chave do app", async () => {
  assert.equal((await call("/api/feed", { key: "errada" })).status, 401);
  env.APP_KEY = undefined;
  assert.equal((await call("/api/feed", { key: "undefined" })).status, 401);
});

test("webhook recusa assinatura errada e ignora outra org", async () => {
  assert.equal((await push({}, "outro")).status, 401);
  const other = await push({ repository: { name: "app", owner: { login: "Intruso" } } });
  assert.equal(other.data.ignored, "outra org");
  assert.equal(calls.length, 0);
});

test("push novo: salva, resume só o último commit e avisa uma vez", async () => {
  const first = await push();
  assert.equal(first.status, 202);
  assert.equal(first.data.inserted, 2);
  await Promise.all(pending);
  assert.equal(to("api.groq.com").length, 1);
  assert.equal(to("fcm.googleapis.com").length, 1);

  const sent = JSON.parse(to("fcm.googleapis.com")[0].body).message;
  assert.equal(sent.topic, "commits");
  assert.equal(sent.data.sha, sha("d"));
  assert.match(sent.notification.title, /Nova mudança em app \(2 commits\)/);
  assert.match(sent.notification.body, /amigo: Resumo da mudança/);

  // o JWT enviado ao Google precisa ter assinatura válida
  const [h, p, s] = new URLSearchParams(to("oauth2.googleapis.com")[0].body).get("assertion").split(".");
  assert.ok(verify("RSA-SHA256", Buffer.from(`${h}.${p}`), publicKey, Buffer.from(s, "base64url")));

  const again = await push(); // GitHub reentregando o mesmo evento
  assert.equal(again.data.inserted, 0);
  await Promise.all(pending);
  assert.equal(to("fcm.googleapis.com").length, 1);
});

test("aviso sai mesmo se a Groq falhar", async () => {
  groqStatus = 429;
  await push();
  await Promise.all(pending);
  assert.match(JSON.parse(to("fcm.googleapis.com")[0].body).message.notification.body, /feat d/);
});

test("primeira carga traz histórico uma vez, sem usar IA", async () => {
  const first = await call("/api/feed");
  assert.equal(first.status, 200);
  assert.deepEqual(first.data.commits.map((c) => c.message), ["commit b", "commit a"]);
  assert.equal(first.data.commits[0].summary, null);
  assert.equal(to("api.groq.com").length, 0);

  const before = calls.length;
  await call("/api/feed");
  assert.equal(calls.length, before);
});

test("paginação do mural não repete nem pula commits", async () => {
  const commits = Array.from({ length: 35 }, (_, i) => ({
    id: i.toString(16).padStart(40, "0"),
    distinct: true,
    message: `n${i}`,
    timestamp: "2026-12-03T10:00:00Z", // datas iguais de propósito
    url: "https://github.com/x",
    author: { name: "A" },
  }));
  env.AUTO_SUMMARY = "false";
  env.FCM_SERVICE_ACCOUNT = undefined;
  await push({ commits });
  const one = await call("/api/feed");
  const two = await call(`/api/feed?cursor=${encodeURIComponent(one.data.next)}`);
  const all = [...one.data.commits, ...two.data.commits].map((c) => c.sha);
  assert.equal(one.data.commits.length, 30);
  assert.equal(new Set(all).size, all.length);
  assert.equal(all.length, 37); // 35 do push + 2 do histórico inicial
  assert.equal(two.data.next, null);
});

test("resumo sob demanda fica em cache e não vaza segredo", async () => {
  const path = `/api/repos/app/commits/${sha("a")}/summary`;
  assert.equal((await call(path, { method: "POST" })).data.summary, "Resumo da mudança.");
  await call(path, { method: "POST" });
  assert.equal(to("api.groq.com").length, 1);

  const prompt = to("api.groq.com")[0].body;
  assert.doesNotMatch(prompt, /hunter2|abcdef123456|ghp_x/);
  assert.match(prompt, /arquivo sensível/);

  const repo = await call("/api/repos/app/commits");
  assert.equal(repo.data.commits.find((c) => c.sha === sha("a")).summary, "Resumo da mudança.");
});

test("limite da Groq vira mensagem clara", async () => {
  groqStatus = 429;
  const res = await call(`/api/repos/app/commits/${sha("a")}/summary`, { method: "POST" });
  assert.equal(res.status, 429);
  assert.match(res.data.error, /Limite grátis/);
});

test("filtro por repositório inclui push de outra branch", async () => {
  env.AUTO_SUMMARY = "false";
  env.FCM_SERVICE_ACCOUNT = undefined;
  await push({ ref: "refs/heads/teste" });
  const res = await call("/api/repos/app/commits");
  assert.deepEqual(res.data.commits.map((c) => c.message), ["feat d", "feat c", "commit b", "commit a"]);
  assert.equal(res.data.commits[0].branch, "teste");
  assert.equal(res.data.next, null);
  assert.equal((await call("/api/repos/../commits/x")).status, 404);
});

test("cadastro, lista e remoção de sites", async () => {
  const add = (body) => call("/api/sites", { method: "POST", body: JSON.stringify(body) });
  assert.equal((await add({ name: "Loja", url: "loja.example.com" })).data.sites[0].url, "https://loja.example.com/");
  assert.equal((await add({ name: "", url: "x.com" })).status, 400);
  assert.equal((await add({ name: "Ruim", url: "javascript://alert(1)" })).status, 400);
  assert.equal((await add({ name: "Loja nova", url: "https://loja.example.com" })).data.sites.length, 1);

  const { id } = (await call("/api/sites")).data.sites[0];
  assert.deepEqual((await call(`/api/sites/${id}`, { method: "DELETE" })).data.sites, []);
});

test("cron avisa freelas uma vez e guarda updated_at", async () => {
  await cron();
  assert.equal(to("fcm.googleapis.com").length, 1);

  const msg = JSON.parse(to("fcm.googleapis.com")[0].body).message;
  assert.equal(msg.topic, "freelas");
  assert.equal(msg.notification, undefined); // data-only
  assert.equal(msg.data.title, "Novas oportunidades — CARTADA");
  assert.equal(msg.data.count, "2");
  assert.equal(msg.data.updated_at, "2026-12-09T17:30:00-03:00");

  const state = await env.DB.prepare("SELECT updated_at FROM freelas_state WHERE id = 1").first();
  assert.equal(state.updated_at, "2026-12-09T17:30:00-03:00");

  await cron(); // mesmo updated_at: silêncio
  assert.equal(to("fcm.googleapis.com").length, 1);
});

test("cron conta só ids novos e não grava quando o FCM falha", async () => {
  await cron();
  const before = to("fcm.googleapis.com").length;

  gistBody = {
    updated_at: "2026-12-09T18:00:00-03:00",
    items: [{ id: "804087" }, { id: "804005" }, { id: "804196" }],
  };
  fcmStatus = 500;
  await cron();
  assert.equal(to("fcm.googleapis.com").length, before + 1);
  const kept = await env.DB.prepare("SELECT updated_at FROM freelas_state WHERE id = 1").first();
  assert.equal(kept.updated_at, "2026-12-09T17:30:00-03:00");

  fcmStatus = 200;
  await cron();
  const sent = JSON.parse(to("fcm.googleapis.com").at(-1).body).message;
  assert.equal(sent.data.count, "1");
  const updated = await env.DB.prepare("SELECT updated_at FROM freelas_state WHERE id = 1").first();
  assert.equal(updated.updated_at, "2026-12-09T18:00:00-03:00");
});

test("cron sem FIREBASE_SERVICE_ACCOUNT não trava nem envia", async () => {
  env.FIREBASE_SERVICE_ACCOUNT = undefined;
  await cron();
  assert.equal(to("fcm.googleapis.com").length, 0);
  assert.equal(await env.DB.prepare("SELECT updated_at FROM freelas_state WHERE id = 1").first(), null);
});
