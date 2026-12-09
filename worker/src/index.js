import { notify } from "./fcm.js";
import { checkFreelas } from "./freelas.js";
import { buildDiff, fromApi, fromPush, gh, redact, validSignature } from "./github.js";
import { summarize } from "./groq.js";
import { HttpError, json, safeEqual } from "./http.js";

const FEED_PAGE = 30;
const HISTORY_PAGE = 20;
const BACKFILL_REPOS = 20; // plano grátis do Worker: até 50 chamadas externas por pedido
const BACKFILL_COMMITS = 5;

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    try {
      if (url.pathname === "/webhook" && request.method === "POST") return await webhook(request, env, ctx);
      if (url.pathname.startsWith("/api/")) {
        const header = request.headers.get("authorization") || "";
        if (!env.APP_KEY || !safeEqual(header, `Bearer ${env.APP_KEY}`)) {
          return json({ error: "Chave do app inválida" }, 401);
        }
        return await api(request, url, env);
      }
      return json({ error: "Não encontrado" }, 404);
    } catch (err) {
      if (!err.status) console.error(err);
      return json({ error: err.status ? err.message : "Erro interno do servidor" }, err.status || 500);
    }
  },

  // Cron de 3h: avisa o tópico "freelas" quando o Gist muda.
  async scheduled(controller, env, ctx) {
    ctx.waitUntil(
      checkFreelas(env).catch((err) => console.error("Freelas agendado falhou:", err.message)),
    );
  },
};

async function api(request, url, env) {
  const path = url.pathname.split("/").filter(Boolean).slice(1);
  const route = `${request.method} ${path[0]}`;

  if (route === "GET feed" && path.length === 1) return json(await feed(env, url.searchParams.get("cursor")));

  if (route === "GET repos" && path.length === 1) {
    const repos = await gh(env, `/orgs/${env.GITHUB_ORG}/repos?sort=pushed&per_page=100`);
    return json({ repos: repos.map((r) => r.name) });
  }

  if (path[0] === "repos" && path[2] === "commits") {
    const repo = path[1];
    if (!/^(?!\.{1,2}$)[A-Za-z0-9_.-]{1,100}$/.test(repo)) throw new HttpError(400, "Repositório inválido");

    if (request.method === "GET" && path.length === 3) {
      const page = Math.max(1, Number.parseInt(url.searchParams.get("page") || "1", 10) || 1);
      return json(await history(env, repo, page));
    }
    if (request.method === "POST" && path.length === 5 && path[4] === "summary") {
      if (!/^[0-9a-f]{40}$/.test(path[3])) throw new HttpError(400, "Commit inválido");
      return json({ summary: await getSummary(env, repo, path[3]) });
    }
  }

  if (route === "GET sites" && path.length === 1) return json(await listSites(env));
  if (route === "POST sites" && path.length === 1) return json(await addSite(env, await request.json().catch(() => null)));
  if (route === "PUT sites" && path.length === 2) {
    return json(await updateSite(env, Number(path[1]), await request.json().catch(() => null)));
  }
  if (route === "DELETE sites" && path.length === 2) {
    await env.DB.prepare("DELETE FROM sites WHERE id = ?1").bind(Number(path[1])).run();
    return json(await listSites(env));
  }

  throw new HttpError(404, "Não encontrado");
}

// ---------- push do GitHub ----------

async function webhook(request, env, ctx) {
  const body = await request.arrayBuffer();
  const signature = request.headers.get("x-hub-signature-256");
  if (!(await validSignature(env.GITHUB_WEBHOOK_SECRET, body, signature))) {
    return json({ error: "Assinatura inválida" }, 401);
  }

  const event = request.headers.get("x-github-event");
  if (event !== "push") return json({ ok: true, ignored: event });

  const payload = JSON.parse(new TextDecoder().decode(body));
  const owner = payload.repository?.owner?.login || payload.repository?.owner?.name || "";
  if (owner.toLowerCase() !== env.GITHUB_ORG.toLowerCase()) return json({ ok: true, ignored: "outra org" });
  if (!payload.ref?.startsWith("refs/heads/")) return json({ ok: true, ignored: "não é branch" });

  const commits = fromPush(payload);
  const inserted = await saveCommits(env, commits);
  // Responde rápido ao GitHub; resumo e aviso seguem em segundo plano.
  if (inserted > 0) ctx.waitUntil(announce(env, commits, payload.pusher?.name));
  return json({ ok: true, inserted }, 202);
}

async function announce(env, commits, pusher) {
  const head = commits[commits.length - 1];
  let text = head.message.split("\n")[0];
  if (env.AUTO_SUMMARY === "true") {
    try {
      text = await getSummary(env, head.repo, head.sha);
    } catch (err) {
      console.error("Resumo automático falhou:", err.message);
    }
  }
  const count = commits.length > 1 ? ` (${commits.length} commits)` : "";
  try {
    await notify(env, {
      title: `Nova mudança em ${head.repo}${count}`,
      body: `${pusher || head.author}: ${text}`.slice(0, 300),
      repo: head.repo,
      sha: head.sha,
    });
  } catch (err) {
    console.error("Aviso falhou:", err.message);
  }
}

// ---------- commits ----------

async function saveCommits(env, commits) {
  if (!commits.length) return 0;
  // Um único comando para qualquer quantidade de commits.
  const result = await env.DB.prepare(
    `INSERT OR IGNORE INTO commits (repo, sha, author, message, date, url, branch)
     SELECT json_extract(value, '$.repo'), json_extract(value, '$.sha'), json_extract(value, '$.author'),
            json_extract(value, '$.message'), json_extract(value, '$.date'), json_extract(value, '$.url'),
            json_extract(value, '$.branch')
     FROM json_each(?1)`,
  )
    .bind(JSON.stringify(commits))
    .run();
  return result.meta.changes;
}

/** Na primeira abertura, traz os últimos commits de cada repositório, sem usar IA. */
async function backfill(env) {
  if (await env.DB.prepare("SELECT value FROM meta WHERE key = 'backfill'").first()) return;

  const repos = await gh(env, `/orgs/${env.GITHUB_ORG}/repos?sort=pushed&per_page=${BACKFILL_REPOS}`);
  if (!repos.length) return;

  const lists = await Promise.all(
    repos.map(async (r) => {
      const list = await gh(env, `/repos/${env.GITHUB_ORG}/${r.name}/commits?per_page=${BACKFILL_COMMITS}`);
      return list.map((c) => fromApi(r.name, c, r.default_branch));
    }),
  );
  await saveCommits(env, lists.flat());
  await env.DB.prepare("INSERT OR REPLACE INTO meta (key, value) VALUES ('backfill', ?1)")
    .bind(new Date().toISOString())
    .run();
}

async function feed(env, cursor) {
  if (!cursor) await backfill(env);
  const [date = null, sha = ""] = cursor ? cursor.split("|") : [];
  const { results } = await env.DB.prepare(
    `SELECT c.repo, c.sha, c.author, c.message, c.date, c.url, c.branch, s.summary
     FROM commits c LEFT JOIN summaries s ON s.repo = c.repo AND s.sha = c.sha
     WHERE ?1 IS NULL OR c.date < ?1 OR (c.date = ?1 AND c.sha < ?2)
     ORDER BY c.date DESC, c.sha DESC
     LIMIT ${FEED_PAGE}`,
  )
    .bind(date, sha)
    .all();
  const last = results[results.length - 1];
  return { commits: results, next: results.length === FEED_PAGE ? `${last.date}|${last.sha}` : null };
}

/** Histórico completo de um repositório, direto do GitHub, página por página. */
async function history(env, repo, page) {
  const list = await gh(env, `/repos/${env.GITHUB_ORG}/${repo}/commits?per_page=${HISTORY_PAGE}&page=${page}`);
  const hasMore = list.length === HISTORY_PAGE;
  let commits = list.map((c) => fromApi(repo, c));

  if (page === 1) {
    // O GitHub lista só a branch principal; junta os pushes recentes de outras branches.
    const { results } = await env.DB.prepare(
      `SELECT repo, sha, author, message, date, url, branch FROM commits
       WHERE repo = ?1 ORDER BY date DESC LIMIT ${HISTORY_PAGE}`,
    )
      .bind(repo)
      .all();
    const seen = new Set(commits.map((c) => c.sha));
    const oldest = hasMore ? commits[commits.length - 1].date : "";
    commits = commits
      .concat(results.filter((c) => !seen.has(c.sha) && c.date >= oldest))
      .sort((a, b) => b.date.localeCompare(a.date));
  }

  const { results } = await env.DB.prepare(
    "SELECT sha, summary FROM summaries WHERE repo = ?1 AND sha IN (SELECT value FROM json_each(?2))",
  )
    .bind(repo, JSON.stringify(commits.map((c) => c.sha)))
    .all();
  const summaries = new Map(results.map((r) => [r.sha, r.summary]));

  return {
    commits: commits.map((c) => ({ ...c, summary: summaries.get(c.sha) ?? null })),
    next: hasMore ? String(page + 1) : null,
  };
}

async function getSummary(env, repo, sha) {
  const cached = await env.DB.prepare("SELECT summary FROM summaries WHERE repo = ?1 AND sha = ?2")
    .bind(repo, sha)
    .first();
  if (cached) return cached.summary;

  const commit = await gh(env, `/repos/${env.GITHUB_ORG}/${repo}/commits/${sha}`);
  const message = redact(commit.commit.message).slice(0, 1000);
  const summary = await summarize(env, repo, message, buildDiff(commit));
  await env.DB.prepare("INSERT OR IGNORE INTO summaries (repo, sha, summary, created_at) VALUES (?1, ?2, ?3, ?4)")
    .bind(repo, sha, summary, new Date().toISOString())
    .run();
  return summary;
}

// ---------- sites ----------

async function listSites(env) {
  const { results } = await env.DB.prepare("SELECT id, name, url FROM sites ORDER BY name COLLATE NOCASE").all();
  return { sites: results };
}

function parseSiteInput(body) {
  const name = String(body?.name ?? "").trim().slice(0, 80);
  let address = String(body?.url ?? "").trim();
  if (address && !/^[a-z][a-z0-9+.-]*:\/\//i.test(address)) address = `https://${address}`;

  let parsed;
  try {
    parsed = new URL(address);
  } catch {
    throw new HttpError(400, "Endereço do site inválido");
  }
  if (!name || !["http:", "https:"].includes(parsed.protocol)) {
    throw new HttpError(400, "Informe o nome e um endereço http(s)");
  }
  return { name, url: parsed.href };
}

async function addSite(env, body) {
  const { name, url } = parseSiteInput(body);
  await env.DB.prepare(
    "INSERT INTO sites (name, url) VALUES (?1, ?2) ON CONFLICT(url) DO UPDATE SET name = excluded.name",
  )
    .bind(name, url)
    .run();
  return listSites(env);
}

async function updateSite(env, id, body) {
  const { name, url } = parseSiteInput(body);
  await env.DB.prepare("UPDATE sites SET name = ?1, url = ?2 WHERE id = ?3")
    .bind(name, url, id)
    .run();
  return listSites(env);
}
