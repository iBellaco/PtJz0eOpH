import {Buffer} from 'node:buffer';
import {allowedAccount, EconomyError, ensure, fingerprint, premiumPurchase, validateInput, DAY} from './policy.mjs';

const project = 'wild-rift-drafting';
const issuer = 'https://securetoken.google.com/' + project;
const jwks = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const oauth = 'https://oauth2.googleapis.com/token';
const database = 'projects/' + project + '/databases/(default)/documents';
const api = 'https://firestore.googleapis.com/v1/' + database;
const algorithm = {name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256'};
const encode = data => Buffer.from(JSON.stringify(data)).toString('base64url');
const seconds = () => Math.floor(Date.now() / 1000);
const invalid = () => new EconomyError('unauthenticated', 'Inicia sesión');

async function identity(request) {
  const bearer = request.headers.get('Authorization') || '';
  if (bearer.length > 8192 || !/^Bearer [\w-]+\.[\w-]+\.[\w-]+$/.test(bearer)) throw invalid();
  const [h, b, s] = bearer.slice(7).split('.');
  const decode = part => JSON.parse(Buffer.from(part, 'base64url').toString());
  let header, claims;
  try { header = decode(h); claims = decode(b); } catch { throw invalid(); }
  const now = seconds();
  if (header?.alg !== 'RS256' || !header.kid || claims?.iss !== issuer || claims.aud !== project ||
      !Number.isSafeInteger(claims.exp) || claims.exp <= now ||
      !Number.isSafeInteger(claims.iat) || claims.iat > now + 30 ||
      !Number.isSafeInteger(claims.auth_time) || claims.auth_time > now + 30 ||
      typeof claims.sub !== 'string' || !/^[\w-]{1,128}$/.test(claims.sub) ||
      claims.email_verified !== true || !claims.firebase?.sign_in_provider ||
      claims.firebase.sign_in_provider === 'anonymous' || claims.firebase.tenant ||
      claims.email === 'coach.guest.reader@gmail.com') throw invalid();
  const response = await fetch(jwks, {signal: AbortSignal.timeout(4000), cf: {cacheTtl: 900, cacheEverything: true}});
  if (!response.ok) throw Error('jwks');
  const key = (await response.json()).keys.find(k => k.kid === header.kid && k.kty === 'RSA');
  if (!key) throw invalid();
  const pub = await crypto.subtle.importKey('jwk', key, algorithm, false, ['verify']);
  if (!await crypto.subtle.verify(algorithm, pub, Buffer.from(s, 'base64url'), Buffer.from(h + '.' + b))) throw invalid();
  return claims;
}

async function accessToken(secret) {
  const account = JSON.parse(secret);
  if (account.project_id !== project || account.type !== 'service_account' ||
      !account.client_email.endsWith('@' + project + '.iam.gserviceaccount.com')) throw Error('configuration');
  const pem = account.private_key.replace(/-----[^-]+-----|\s/g, '');
  const key = await crypto.subtle.importKey('pkcs8', Buffer.from(pem, 'base64'), algorithm, false, ['sign']);
  const iat = seconds();
  const jwt = encode({alg: 'RS256', typ: 'JWT', kid: account.private_key_id}) + '.' +
    encode({iss: account.client_email, scope: 'https://www.googleapis.com/auth/datastore',
      aud: oauth, iat, exp: iat + 600});
  const sig = await crypto.subtle.sign(algorithm, key, Buffer.from(jwt));
  const response = await fetch(oauth, {method: 'POST', redirect: 'error', signal: AbortSignal.timeout(4000),
    body: new URLSearchParams({grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: jwt + '.' + Buffer.from(sig).toString('base64url')})});
  if (!response.ok) throw Error('oauth');
  const token = (await response.json()).access_token;
  if (!token) throw Error('oauth');
  return token;
}

function value(v) {
  if (typeof v === 'string') return {stringValue: v};
  if (typeof v === 'boolean') return {booleanValue: v};
  if (Number.isSafeInteger(v)) return {integerValue: String(v)};
  if (v instanceof Date) return {timestampValue: v.toISOString()};
  if (Array.isArray(v)) return {arrayValue: {values: v.map(value)}};
  if (v && typeof v === 'object') return {mapValue: {fields: fields(v)}};
  throw Error('unsupported field');
}
function fields(data) {
  return Object.fromEntries(Object.entries(data).map(([k, v]) => [k, value(v)]));
}
function read(doc) {
  if (!doc) return undefined;
  return Object.fromEntries(Object.entries(doc.fields || {}).map(([k,v]) =>
    [k, v.integerValue !== undefined ? Number(v.integerValue) :
      v.timestampValue ? Date.parse(v.timestampValue) : v.stringValue ?? v.booleanValue ?? v.doubleValue ?? null]));
}
const checkConflict = ok => ensure(ok, 'already-exists', 'Operación en conflicto');

function settlement(claims, input, documents, now) {
  const {sub: uid} = claims;
  const {id, plan, currency} = input;
  const [account, deletion, previous, lock, queued] = documents;
  allowedAccount(account, deletion);
  const result = {ok: true, status: 'APPROVED', uid, operationId: id};
  if (previous) {
    checkConflict(previous.actorUid === uid && previous.action === 'PURCHASE' &&
      previous.plan === plan && previous.currency === currency && previous.status === 'APPROVED');
    return {result: {...result, replay: true}};
  }
  // Do not compete with a pre-migration payment or debit an already reserved plan.
  const pending = record => ['PENDING','PROCESSING','REVIEW'].includes(record?.status);
  checkConflict(!account.pendingPremiumSubscriptionId && !pending(lock) && !queued);
  const {cost, days, label, until, remaining} = premiumPurchase(account, plan, currency, now, claims.admin === true);
  const field = currency === 'BLUE' ? 'blueEssence' : 'orangeEssence';
  const amount = cost + (currency === 'BLUE' ? ' EA' : ' EN');
  const expires = new Date(until).toISOString();
  const pt = input.language === 'pt';
  const title = pt ? 'Assinatura Premium ativada' : 'Suscripción Premium activada';
  const content = pt ? 'Foram descontadas ' + amount + '. Premium ativo até ' + expires :
    'Se descontaron ' + amount + '. Premium activo hasta ' + expires;
  const planName = 'Suscripción Premium ' + label;
  const receipt = {id, timestamp: now, durationMillis: days * DAY, source: 'ESSENCE_PURCHASE',
    planName, amount: '-' + amount, status: 'Completado'};
  const createdAt = new Date(now);
  const common = {userId: uid, subscriptionId: id, plan, currency, cost, days, status: 'APPROVED',
    automatic: true, chargeOnApproval: false, essenceDebited: true, resolvedAtMillis: now};
  const notice = {timestamp: now, createdAt, subscriptionId: id, content};
  const reportId = 'subscription_' + id;
  const messageId = 'subscription_result_' + id;
  const write = (path, data, create = true) => ({
    update: {name: database + '/' + path, fields: fields(data)},
    ...(create ? {currentDocument: {exists: false}} : {updateMask: {fieldPaths: Object.keys(data)}})
  });
  const user = 'users/' + uid;
  const writes = [
    write(user, {[field]: remaining, premiumUntil: until, subscriptionPlan: planName, lastEconomyOperation: id}, false),
    write(user + '/economy_operations/' + id, {...common, id, actorUid: uid, action: 'PURCHASE',
      fingerprint: fingerprint(input), timestamp: now, createdAt, receipt, kind: 'PREMIUM_PURCHASE',
      billingMode: 'IMMEDIATE', charged: cost, premiumUntil: until}),
    write(user + '/subscription_history/' + id, receipt),
    write('premium_subscription_locks/' + uid, {...common, updatedAtMillis: now, updatedAt: createdAt}, false),
    write('pending_premium_subscriptions/' + id, {...common, id, operationId: id, label, isApproved: true,
      billingMode: 'IMMEDIATE', resolvedAt: createdAt, premiumUntil: until, automaticAtMillis: now, requestVersion: 4}),
    write(user + '/messages/' + messageId, {...notice, id: messageId, title, tag: 'GENERAL', panel: 'INBOX',
      timestampMillis: now, isRead: false, status: 'APPROVED', historyRecord: receipt}),
    write('support_reports/' + reportId, {...notice, id: reportId, reportId, subscriberUid: uid,
      userId: uid, title, description: content, tag: 'SUSCRIPCION', type: 'SUSCRIPCION', panel: 'FEEDBACK',
      staffVisible: false, adminOnly: true, userCanReply: false, staffRead: true, status: 'AUTO_APPROVED',
      isCompleted: true, premiumDecision: 'AUTO_APPROVED', premiumDecisionAtMillis: now,
      premiumUntil: until, updatedAt: createdAt, lastMessageAt: createdAt, conversation: []})
  ];
  return {writes, result: {...result, replay: false}};
}

// Read the account, deletion block, idempotency record and legacy locks in one serializable transaction.
export async function purchase(claims, input, token) {
  const uid = claims.sub;
  const documents = ['users/' + uid, 'account_deletions/' + uid, 'users/' + uid + '/economy_operations/' + input.id,
    'premium_subscription_locks/' + uid, 'economy_requests/' + uid + '~' + input.id].map(p => database + '/' + p);
  async function post(method, body) {
    const response = await fetch(api + ':' + method, {method: 'POST', redirect: 'error',
      signal: AbortSignal.timeout(6000), headers: {Authorization: 'Bearer ' + token, 'Content-Type': 'application/json'},
      body: JSON.stringify(body)});
    if (response.status === 409) throw Error('conflict');
    if (!response.ok) throw Error('firestore-' + response.status);
    return response.json();
  }
  for (let attempt = 0; attempt < 3; attempt++) {
    let transaction;
    try {
      const rows = await post('batchGet', {documents, newTransaction: {readWrite: {}},
        mask: {fieldPaths: ['role','secondaryRole','banned','premiumUntil','pendingPremiumSubscriptionId',
          'blueEssence','orangeEssence','status','actorUid','action','plan','currency']}});
      transaction = rows.find(r => r.transaction)?.transaction;
      const docs = new Map(rows.filter(r => r.found || r.missing).map(r => [r.found?.name ?? r.missing, read(r.found)]));
      if (!transaction || !documents.every(name => docs.has(name))) throw Error('incomplete read');
      const {writes, result} = settlement(claims, input, documents.map(name => docs.get(name)), Date.now());
      if (writes) {
        await post('commit', {transaction, writes});
        transaction = undefined;
      }
      return result;
    } catch (error) {
      if (error.message !== 'conflict' || attempt === 2) throw error;
    } finally {
      if (transaction) await post('rollback', {transaction}).catch(() => {});
    }
  }
}

const reply = (data, status = 200) => Response.json(data, {status, headers: {'Cache-Control':'no-store'}});
const failure = (status, code, message) => reply({error:{status:code, message}}, status);
export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (path === '/health' && request.method === 'GET') {
      return reply({service:'coach-economy', version:1, configured: Boolean(env.FIREBASE_SERVICE_ACCOUNT)});
    }
    if (path !== '/v1/premium') return new Response(null, {status:404});
    if (request.method !== 'POST') return new Response(null, {status:405});
    try {
      const claims = await identity(request);
      ensure(/^application\/json(;|$)/i.test(request.headers.get('Content-Type') || '') &&
        /^[1-9]\d{0,3}$/.test(request.headers.get('Content-Length') || '') &&
        Number(request.headers.get('Content-Length')) <= 2048, 'invalid-argument', 'Formato no válido');
      const envelope = await request.json().catch(() => null);
      ensure(envelope?.data?.action === 'PURCHASE' && envelope.data.expectedUid === claims.sub,
        'invalid-argument', 'Operación no válida');
      const {expectedUid, ...raw} = envelope.data;
      const input = validateInput(raw);
      ensure(typeof input.plan === 'string' && /^[A-Z_]{1,32}$/.test(input.plan) &&
        ['BLUE','ORANGE'].includes(input.currency), 'invalid-argument', 'Plan no válido');
      const token = await accessToken(env.FIREBASE_SERVICE_ACCOUNT);
      return reply({result: await purchase(claims, input, token)});
    } catch (error) {
      if (error instanceof EconomyError) {
        const status = {'invalid-argument':400, unauthenticated:401, 'permission-denied':403,
          'failed-precondition':400, 'already-exists':409}[error.code] ?? 400;
        return failure(status, error.code.replaceAll('-', '_').toUpperCase(), error.message);
      }
      const reason = /^(jwks|oauth|configuration|conflict|firestore-\d{3})$/.test(error.message) ? error.message : 'service';
      console.error(JSON.stringify({message:'premium unavailable', reason}));
      return failure(503, 'UNAVAILABLE', 'No se pudo confirmar la compra');
    }
  }
};
