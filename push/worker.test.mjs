// node --test push/
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync, createSign } from 'node:crypto';
import worker from './worker.js';

const pair = () => generateKeyPairSync('rsa', { modulusLength: 2048 });
const user = pair(), service = pair(), stranger = pair();
const env = {
  SERVICE_ACCOUNT: JSON.stringify({
    project_id: 'proy', client_email: 'x@proy.iam',
    private_key: service.privateKey.export({ type: 'pkcs8', format: 'pem' }),
  }),
};
const couple = 'a'.repeat(32), me = '11111111-1111-1111-1111-111111111111', them = '22222222-2222-2222-2222-222222222222';

const b64 = (v) => Buffer.from(JSON.stringify(v)).toString('base64url');
function idToken(changes = {}, key = user.privateKey) {
  const now = Math.floor(Date.now() / 1000);
  const claims = { aud: 'proy', iss: 'https://securetoken.google.com/proy', sub: 'u', iat: now, exp: now + 600, ...changes };
  const unsigned = `${b64({ alg: 'RS256', kid: 'k1' })}.${b64(claims)}`;
  return `${unsigned}.${createSign('RSA-SHA256').update(unsigned).sign(key, 'base64url')}`;
}

let calls, fcmStatus;
globalThis.fetch = async (url, init = {}) => {
  url = String(url);
  calls.push({ url, ...init });
  if (url.includes('securetoken@system')) return Response.json({ keys: [{ ...user.publicKey.export({ format: 'jwk' }), kid: 'k1' }] });
  if (url.includes('oauth2')) return Response.json({ access_token: 'acceso', expires_in: 3600 });
  if (url.includes('fcm.googleapis')) return new Response('{}', { status: fcmStatus });
  if (init.method === 'DELETE') return new Response('{}');
  const doc = (id, token) => ({ name: `x/couples/${couple}/tokens/${id}`, fields: { token: { stringValue: token } } });
  return Response.json({ documents: [doc(me, 'mio'), doc(them, 'suyo')] });
};

function call(token, body = { coupleId: couple, deviceId: me }) {
  calls = [];
  return worker.fetch(new Request('https://w/', {
    method: 'POST', headers: { Authorization: `Bearer ${token}` }, body: JSON.stringify(body),
  }), env);
}
const pushes = () => calls.filter((c) => c.url.includes('fcm.googleapis')).map((c) => JSON.parse(c.body).message);

test('avisa solo al otro teléfono, sin contenido', async () => {
  fcmStatus = 200;
  const res = await call(idToken());
  assert.deepEqual(await res.json(), { sent: 1 });
  assert.deepEqual(pushes(), [{ token: 'suyo', data: { k: 'sync' }, android: { priority: 'HIGH' } }]);
});

test('borra la dirección que ya no existe', async () => {
  fcmStatus = 404;
  assert.deepEqual(await (await call(idToken())).json(), { sent: 0 });
  assert.ok(calls.some((c) => c.method === 'DELETE' && c.url.endsWith(`/tokens/${them}`)));
});

test('rechaza tokens ajenos, caducados o de otro proyecto', async () => {
  for (const bad of ['', 'a.b.c', idToken({ exp: 1 }), idToken({ aud: 'otro' }), idToken({}, stranger.privateKey)]) {
    assert.equal((await call(bad)).status, 401);
    assert.equal(pushes().length, 0);
  }
});

test('rechaza rutas inventadas', async () => {
  assert.equal((await call(idToken(), { coupleId: '../../otra/coleccion', deviceId: me })).status, 400);
});
