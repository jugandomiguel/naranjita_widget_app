// Servidor de avisos (Cloudflare Workers, plan gratuito). No ve contenido: solo manda un «hay algo nuevo»
// al otro teléfono de la pareja. Secreto SERVICE_ACCOUNT: el JSON de la cuenta de servicio de Firebase.

const JWKS = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const TOKEN_URL = 'https://oauth2.googleapis.com/token';
const SCOPES = 'https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging';
const ID = /^[A-Za-z0-9-]{16,64}$/;
const RSA = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };

export default {
  async fetch(request, env) {
    if (request.method !== 'POST') return new Response(null, { status: 405 });
    try {
      const account = JSON.parse(env.SERVICE_ACCOUNT);
      const idToken = (request.headers.get('Authorization') ?? '').replace(/^Bearer /, '');
      if (!(await validUser(idToken, account.project_id))) return new Response(null, { status: 401 });
      const body = await request.json().catch(() => null);
      if (!ID.test(body?.coupleId) || !ID.test(body?.deviceId)) return new Response(null, { status: 400 });
      const sent = await notify(account, body.coupleId, body.deviceId);
      return Response.json({ sent });
    } catch (e) {
      console.error(e.message);
      return new Response(null, { status: 500 });
    }
  },
};

/** Avisa a todos los teléfonos de la pareja menos al que envía. Devuelve a cuántos llegó. */
async function notify(account, coupleId, deviceId) {
  const auth = { Authorization: `Bearer ${await accessToken(account)}` };
  const docs = `https://firestore.googleapis.com/v1/projects/${account.project_id}/databases/(default)/documents`;
  const list = await fetch(`${docs}/couples/${coupleId}/tokens?pageSize=10`, { headers: auth });
  if (!list.ok) throw new Error(`Firestore ${list.status}`);
  const { documents = [] } = await list.json();
  let sent = 0;
  for (const doc of documents) {
    const id = doc.name.split('/').pop();
    const token = doc.fields?.token?.stringValue;
    if (id === deviceId || !token) continue;
    const res = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
      method: 'POST',
      headers: { ...auth, 'Content-Type': 'application/json' },
      body: JSON.stringify({ message: { token, data: { k: 'sync' }, android: { priority: 'HIGH' } } }),
    });
    if (res.ok) sent++;
    // App desinstalada o dirección caducada: se borra.
    else if (res.status === 404) await fetch(`${docs}/couples/${coupleId}/tokens/${id}`, { method: 'DELETE', headers: auth });
    else console.error(`FCM ${res.status}`);
  }
  return sent;
}

let cached; // { email, token, until }

async function accessToken(account) {
  const now = Math.floor(Date.now() / 1000);
  if (cached?.email === account.client_email && cached.until > now) return cached.token;
  const unsigned = `${encode({ alg: 'RS256', typ: 'JWT' })}.${encode({
    iss: account.client_email, scope: SCOPES, aud: TOKEN_URL, iat: now, exp: now + 3600,
  })}`;
  const pem = account.private_key.replace(/-----[^-]+-----|\s/g, '');
  const key = await crypto.subtle.importKey('pkcs8', Uint8Array.from(atob(pem), (c) => c.charCodeAt(0)), RSA, false, ['sign']);
  const signature = await crypto.subtle.sign(RSA, key, new TextEncoder().encode(unsigned));
  const res = await fetch(TOKEN_URL, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: `${unsigned}.${base64url(new Uint8Array(signature))}`,
    }),
  });
  if (!res.ok) throw new Error(`OAuth ${res.status}`);
  const { access_token, expires_in } = await res.json();
  cached = { email: account.client_email, token: access_token, until: now + expires_in - 60 };
  return access_token;
}

let jwks; // { keys, until }

/** Comprueba que quien llama trae un token de Firebase de este proyecto (la firma y la caducidad). */
async function validUser(token, project) {
  try {
    const [head, payload, signature, extra] = token.split('.');
    if (!signature || extra !== undefined) return false;
    const { alg, kid } = decode(head);
    const claims = decode(payload);
    const now = Date.now() / 1000;
    if (alg !== 'RS256' || claims.aud !== project || claims.iss !== `https://securetoken.google.com/${project}`) return false;
    if (!claims.sub || !(claims.exp > now) || !(claims.iat <= now + 300)) return false;
    if (!jwks || jwks.until < now || !jwks.keys.some((k) => k.kid === kid)) {
      const res = await fetch(JWKS);
      if (!res.ok) return false;
      jwks = { keys: (await res.json()).keys, until: now + 3600 };
    }
    const jwk = jwks.keys.find((k) => k.kid === kid);
    if (!jwk) return false;
    const key = await crypto.subtle.importKey('jwk', jwk, RSA, false, ['verify']);
    return crypto.subtle.verify(RSA, key, bytes(signature), new TextEncoder().encode(`${head}.${payload}`));
  } catch {
    return false;
  }
}

const base64url = (data) => btoa(String.fromCharCode(...data)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const encode = (value) => base64url(new TextEncoder().encode(JSON.stringify(value)));
const bytes = (text) => Uint8Array.from(atob(text.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0));
const decode = (text) => JSON.parse(new TextDecoder().decode(bytes(text)));
