import { sendToTopic } from "./fcm.js";

// Gist público com os freelas da CARTADA (mesmo arquivo que o app lê).
const GIST_URL =
  "https://gist.githubusercontent.com/JanGustavo/39cb81207a102d49100f85f208a19783/raw/freelas.json";
const TOPIC = "freelas";
const TITLE = "Novas oportunidades — CARTADA";

function parseIds(value) {
  try {
    const list = JSON.parse(value || "[]");
    return Array.isArray(list) ? list.map(String) : [];
  } catch {
    return [];
  }
}

/**
 * Confere o Gist e, quando o updated_at muda, avisa o tópico "freelas".
 * Só grava o novo updated_at depois que o FCM aceita a mensagem.
 */
export async function checkFreelas(env) {
  if (!env.FIREBASE_SERVICE_ACCOUNT) {
    console.error(
      "freelas: segredo FIREBASE_SERVICE_ACCOUNT não configurado; rode `wrangler secret put FIREBASE_SERVICE_ACCOUNT`",
    );
    return { skipped: "sem segredo" };
  }

  let account;
  try {
    account = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT);
  } catch {
    console.error("freelas: FIREBASE_SERVICE_ACCOUNT não é um JSON válido");
    return { skipped: "segredo inválido" };
  }

  const res = await fetch(GIST_URL, { headers: { "cache-control": "no-cache" } });
  if (!res.ok) throw new Error(`Gist respondeu ${res.status}`);

  const data = await res.json();
  const updatedAt = String(data?.updated_at ?? "").trim();
  if (!updatedAt) throw new Error("Gist sem updated_at");
  const items = Array.isArray(data?.items) ? data.items : [];

  // Tabela própria dos freelas; não toca em sites nem nas outras tabelas.
  await env.DB.prepare(
    `CREATE TABLE IF NOT EXISTS freelas_state (
       id         INTEGER PRIMARY KEY CHECK (id = 1),
       updated_at TEXT NOT NULL,
       item_ids   TEXT NOT NULL DEFAULT '[]'
     )`,
  ).run();

  const state = await env.DB.prepare("SELECT updated_at, item_ids FROM freelas_state WHERE id = 1").first();
  if (state?.updated_at === updatedAt) return { skipped: "sem mudança" };

  const ids = items.map((item) => String(item?.id ?? "")).filter(Boolean);
  const previous = new Set(parseIds(state?.item_ids));
  const count = state ? ids.filter((id) => !previous.has(id)).length : ids.length;

  await sendToTopic(account, {
    topic: TOPIC,
    data: {
      title: TITLE,
      count: String(count),
      updated_at: updatedAt,
    },
  });

  await env.DB.prepare(
    `INSERT INTO freelas_state (id, updated_at, item_ids) VALUES (1, ?1, ?2)
     ON CONFLICT(id) DO UPDATE SET updated_at = excluded.updated_at, item_ids = excluded.item_ids`,
  )
    .bind(updatedAt, JSON.stringify(ids))
    .run();

  return { count, updatedAt };
}
