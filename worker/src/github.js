import { HttpError, safeEqual } from "./http.js";

export async function gh(env, path) {
  const res = await fetch(`https://api.github.com${path}`, {
    headers: {
      Authorization: `Bearer ${env.GITHUB_TOKEN}`,
      Accept: "application/vnd.github+json",
      "User-Agent": "mural-decartada",
    },
  });
  if (res.status === 409) return []; // repositório ainda sem commits
  if (!res.ok) throw new HttpError(502, `GitHub respondeu ${res.status}. Confira o token e o nome da org.`);
  return res.json();
}

/** Commit vindo da API REST. */
export function fromApi(repo, c, branch = "") {
  return {
    repo,
    sha: c.sha,
    author: c.author?.login || c.commit.author?.name || "desconhecido",
    message: c.commit.message.slice(0, 2000),
    date: new Date(c.commit.committer?.date || c.commit.author.date).toISOString(),
    url: c.html_url,
    branch,
  };
}

/** Commits novos vindos do webhook de push (do mais antigo para o mais novo). */
export function fromPush(payload) {
  const branch = payload.ref.replace("refs/heads/", "");
  return (payload.commits || [])
    .filter((c) => c.distinct !== false)
    .map((c) => ({
      repo: payload.repository.name,
      sha: c.id,
      author: c.author.username || c.author.name,
      message: c.message.slice(0, 2000),
      date: new Date(c.timestamp).toISOString(),
      url: c.url,
      branch,
    }));
}

export async function validSignature(secret, body, header) {
  if (!secret || !header) return false;
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const mac = await crypto.subtle.sign("HMAC", key, body);
  const hex = [...new Uint8Array(mac)].map((b) => b.toString(16).padStart(2, "0")).join("");
  return safeEqual(`sha256=${hex}`, header);
}

// O diff sai da sua conta e vai para a Groq: nada de segredo junto.
const SENSITIVE_FILE =
  /(^|\/)(\.env[^/]*|\.dev\.vars|id_rsa|id_ed25519|[^/]*\.(pem|key|p12|pfx|jks|keystore)|[^/]*(secret|credential|service[-_]?account|adminsdk)[^/]*|google-services\.json)$/i;
const GENERATED_FILE =
  /(^|\/)(package-lock\.json$|pnpm-lock\.yaml$|[^/]*\.lock$|[^/]*\.min\.(js|css)$|dist\/|build\/|node_modules\/)/i;
const TOKENS =
  /gsk_[A-Za-z0-9]{20,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{30,}|sk-[A-Za-z0-9_-]{20,}|AKIA[0-9A-Z]{16}|-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?(-----END [A-Z ]*PRIVATE KEY-----|$)/g;
const ASSIGNMENTS =
  /((?:password|passwd|senha|secret|token|api[_-]?key)\w*["']?\s*[:=]\s*["'])[^"'\n]{6,}(["'])/gi;

export const redact = (text) => text.replace(TOKENS, "[REMOVIDO]").replace(ASSIGNMENTS, "$1[REMOVIDO]$2");

/** Monta um diff curto para caber no limite grátis da Groq. */
export function buildDiff(commit, max = 6000) {
  let out = "";
  for (const file of commit.files || []) {
    let patch = file.patch || "[sem texto: binário ou grande demais]";
    if (SENSITIVE_FILE.test(file.filename)) patch = "[conteúdo omitido: arquivo sensível]";
    else if (GENERATED_FILE.test(file.filename)) patch = "[conteúdo omitido: arquivo gerado]";
    out += `\n### ${file.filename} (${file.status}, +${file.additions} -${file.deletions})\n`;
    out += redact(patch).slice(0, 1500);
    if (out.length >= max) break;
  }
  return out.slice(0, max);
}
