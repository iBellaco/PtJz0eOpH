import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync, sign} from 'node:crypto';
import worker from '../cloudflare.mjs';

const url = 'https://coach-economy.barbachavezdiego.workers.dev/v1/premium';
const project = 'wild-rift-drafting';
const {privateKey, publicKey} = generateKeyPairSync('rsa', {modulusLength:2048});
const key = {...publicKey.export({format:'jwk'}), kid:'demo'};
const env = {FIREBASE_SERVICE_ACCOUNT:JSON.stringify({project_id:project, type:'service_account',
  client_email:'test@' + project + '.iam.gserviceaccount.com',
  private_key:privateKey.export({format:'pem', type:'pkcs8'})})};
const part = data => Buffer.from(JSON.stringify(data)).toString('base64url');
function jwt(uid, overrides = {}) {
  const now = Math.floor(Date.now()/1000);
  const payload = part({alg:'RS256', kid:'demo'}) + '.' + part({sub:uid, aud:project,
    iss:'https://securetoken.google.com/' + project, firebase:{sign_in_provider:'password'},
    email_verified:true, exp:now+600, iat:now, auth_time:now, ...overrides});
  return payload + '.' + sign('sha256', Buffer.from(payload), privateKey).toString('base64url');
}
async function call(uid, id, fields = {}, token = jwt(uid)) {
  const body = JSON.stringify({data:{id, action:'PURCHASE', plan:'MONTHLY', currency:'BLUE',
    language:'es', expectedUid:uid, ...fields}});
  const response = await worker.fetch(new Request(url, {method:'POST', body, headers:{
    Authorization:'Bearer ' + token, 'Content-Type':'application/json', 'Content-Length':String(Buffer.byteLength(body))
  }}), env);
  return {status:response.status, ...await response.json()};
}
function mockGoogle(t, db) {
  t.mock.method(globalThis, 'fetch', async (target, init) => {
    if (target.startsWith('https://www.googleapis.com/service_accounts/v1/jwk/')) return Response.json({keys:[key]});
    if (target === 'https://oauth2.googleapis.com/token') return Response.json({access_token:'owner'});
    if (db && target.startsWith('https://firestore.googleapis.com/v1/')) return db(target,init);
    throw Error('Unexpected request');
  });
}

test('signed token must match project, user and verified session', async t => {
  mockGoogle(t);
  for (const token of ['', jwt('alice',{aud:'other'}), jwt('alice',{exp:1}), jwt('alice',{email_verified:false}),
    jwt('alice',{firebase:{sign_in_provider:'anonymous'}}), jwt('alice')+'x']) {
    assert.equal((await call('alice','payment1',{},token)).status,401);
  }
  for (const data of [{action:'ADJUST'}, {cost:0}, {expectedUid:'bob'}, {plan:'constructor'}, {currency:'CASH'}]) {
    assert.equal((await call('alice','payment1',data)).status,400);
  }
});

const emulator = process.env.FIRESTORE_EMULATOR_HOST;
test('Firestore atomic settlement, legacy locks, retry and duplicate prevention', {skip:!emulator}, async t => {
  assert.match(emulator, /^127\.0\.0\.1:\d+$/);
  const local = 'http://' + emulator + '/v1/projects/demo-coach/databases/(default)/documents';
  const realFetch = globalThis.fetch;
  const uid = 'test-' + crypto.randomUUID();
  const user = '/users/' + uid;
  const write = async (path, fields) => {
    const response = await realFetch(local + path, {method:'PATCH', headers:{Authorization:'Bearer owner',
      'Content-Type':'application/json'}, body:JSON.stringify({fields})});
    assert.equal(response.status,200);
  };
  const read = async path => (await (await realFetch(local + path, {headers:{Authorization:'Bearer owner'}})).json()).fields;
  let drop = false;
  mockGoogle(t, async (target, init) => {
    const response = await realFetch(local + target.slice(target.lastIndexOf(':')), {...init,
      body:init.body.replaceAll(project,'demo-coach')});
    if (drop && target.endsWith(':commit') && response.ok) {
      drop = false;
      throw Error('Lost acknowledgement');
    }
    if (!response.ok && response.status !== 409) console.error(await response.clone().text());
    const json = await response.text();
    return new Response(json.replaceAll('demo-coach',project), {status:response.status});
  });
  const until = Date.now() + 86400000;
  await write(user, {blueEssence:{integerValue:'1570'},orangeEssence:{integerValue:'9'},
    premiumUntil:{timestampValue:new Date(until).toISOString()},role:{stringValue:'free'}});
  const id = crypto.randomUUID();
  const attempts = await Promise.all([call(uid,id),call(uid,id)]);
  assert.deepEqual(attempts.map(a=>a.status),[200,200]);
  assert.equal(attempts.filter(a=>a.result.replay).length,1);
  assert.equal((await read(user)).blueEssence.integerValue,'1470');
  assert.equal(Number((await read(user)).premiumUntil.integerValue),until+30*86400000);
  assert.equal((await read(user+'/subscription_history/'+id)).amount.stringValue,'-100 EA');
  assert.equal((await read(user+'/messages/subscription_result_'+id)).status.stringValue,'APPROVED');
  assert.equal((await read('/support_reports/subscription_'+id)).adminOnly.booleanValue,true);
  assert.equal((await call(uid,id,{currency:'ORANGE'})).status,409);
  const second = crypto.randomUUID();
  drop = true;
  assert.equal((await call(uid,second,{currency:'ORANGE'})).status,503);
  assert.equal((await call(uid,second,{currency:'ORANGE',language:'pt'})).result.replay,true);
  assert.equal((await read(user)).orangeEssence.integerValue,'0');
  assert.equal(Number((await read(user)).premiumUntil.integerValue),until+60*86400000);
  const third = crypto.randomUUID();
  assert.equal((await call(uid,third,{currency:'ORANGE'})).error.message,'Esencias insuficientes');
  assert.equal(await read(user+'/economy_operations/'+third),undefined);
  // Two distinct confirmations cannot spend the same last 100 EA.
  const competing = 'test-' + crypto.randomUUID();
  const other = '/users/' + competing;
  await write(other, {blueEssence:{integerValue:'100'}, role:{stringValue:'free'}});
  const race = await Promise.all([call(competing,crypto.randomUUID()),call(competing,crypto.randomUUID())]);
  assert.equal(race.filter(r=>r.result?.status === 'APPROVED').length,1);
  assert.equal(race.filter(r=>r.error?.message === 'Esencias insuficientes').length,1);
  assert.equal((await read(other)).blueEssence.integerValue,'0');
  await write(other, {banned:{booleanValue:true},blueEssence:{integerValue:'100'}});
  assert.equal((await call(competing,crypto.randomUUID())).status,403);
  assert.equal((await read(other)).blueEssence.integerValue,'100');
  await write('/premium_subscription_locks/'+uid,{status:{stringValue:'PENDING'}});
  assert.equal((await call(uid,third)).status,409);
  await write('/account_deletions/'+uid,{status:{stringValue:'PROCESSING'}});
  assert.equal((await call(uid,third)).status,400);
  assert.equal((await read(user)).blueEssence.integerValue,'1470');
});
