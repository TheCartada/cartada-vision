// Aviso no celular via Firebase Cloud Messaging (HTTP v1), sem SDK.
let cache = { email: null, token: null, expires: 0 };

const base64url = (buffer) =>
  btoa(String.fromCharCode(...new Uint8Array(buffer)))
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");

const encode = (object) => base64url(new TextEncoder().encode(JSON.stringify(object)));

async function accessToken(account) {
  const now = Math.floor(Date.now() / 1000);
  if (cache.email === account.client_email && cache.expires > now + 60) return cache.token;

  const unsigned = `${encode({ alg: "RS256", typ: "JWT" })}.${encode({
    iss: account.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  })}`;

  const pem = account.private_key.replace(/-----[^-]+-----|\s/g, "");
  const key = await crypto.subtle.importKey(
    "pkcs8",
    Uint8Array.from(atob(pem), (c) => c.charCodeAt(0)),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned));

  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${unsigned}.${base64url(signature)}`,
    }).toString(),
  });
  if (!res.ok) throw new Error(`Login no Google respondeu ${res.status}`);

  const data = await res.json();
  cache = { email: account.client_email, token: data.access_token, expires: now + data.expires_in };
  return cache.token;
}

/** Envia uma mensagem data-only para um tópico (o app mostra o aviso local). */
export async function sendToTopic(account, { topic, data }) {
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${await accessToken(account)}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      message: {
        topic,
        data,
        android: { priority: "HIGH" },
      },
    }),
  });
  if (!res.ok) throw new Error(`FCM respondeu ${res.status}`);
  return true;
}

/** Envia para todos os celulares inscritos no tópico "commits". */
export async function notify(env, { title, body, repo, sha }) {
  if (!env.FCM_SERVICE_ACCOUNT) return false; // avisos ainda não configurados
  const account = JSON.parse(env.FCM_SERVICE_ACCOUNT);
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${await accessToken(account)}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      message: {
        topic: "commits",
        notification: { title, body },
        data: { repo, sha },
        android: { priority: "HIGH", notification: { channel_id: "commits" } },
      },
    }),
  });
  if (!res.ok) throw new Error(`FCM respondeu ${res.status}`);
  return true;
}
