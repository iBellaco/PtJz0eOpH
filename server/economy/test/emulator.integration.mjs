import {initializeApp, deleteApp} from 'firebase-admin/app';
import {getFirestore, Timestamp} from 'firebase-admin/firestore';
import assert from 'node:assert/strict';
import {getAuth} from 'firebase-admin/auth';
import {processQueue} from '../queue.mjs';
import {executeEconomy} from '../service.mjs';
import {maintainEconomy} from '../maintenance.mjs';
if (!/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? '')) throw new Error('Isolated emulator required; production writes prohibited.');
const app = initializeApp({projectId: 'demo-coach-tests'}, 'economy-tests'), db = getFirestore(app);
const auth = (uid, admin = false) => ({uid, token: {admin, email: `${uid}@test.invalid`, firebase: {sign_in_provider: 'password'}}});
const owner = auth('economy-server'), admin = auth('economy-admin', true), other = auth('economy-other');
const base = {role: 'creador', secondaryRole: 'streamer', blueEssence: 10000, orangeEssence: 1000, premiumUntil: Timestamp.fromMillis(Date.now() + 90 * 86400000)};
let passed = 0;
async function test(name, fn) { await fn(); console.log(`PASS server economy: ${name}`); passed++; }
const call = (action, id, fields = {}, caller = action === 'REDEEM' ? auth(owner.uid, true) : owner) => executeEconomy(db, caller, {action, id, ...fields});
try {
  for (const uid of [owner.uid, admin.uid, other.uid]) await db.doc(`users/${uid}`).set({...base, role: uid === admin.uid ? 'admin' : 'creador'});
  await test('Premium purchase validates, charges and activates atomically', async () => {
    const ref = db.doc(`users/${owner.uid}`), before = (await ref.get()).data();
    const purchaseId = 'premium_monthly_blue_pending';
    await call('PURCHASE', purchaseId, {plan: 'MONTHLY', currency: 'BLUE'});
    const after = (await ref.get()).data();
    const old = before.premiumUntil.toMillis?.() ?? before.premiumUntil;
    assert.equal(after.premiumUntil, old + 30 * 86400000);
    assert.equal(after.blueEssence, before.blueEssence - 100);
    const pending = await db.doc(`pending_premium_subscriptions/${purchaseId}`).get();
    assert.equal(pending.get('status'), 'APPROVED');
    assert.equal(pending.get('chargeOnApproval'), false);
    assert.equal(pending.get('essenceDebited'), true);
    assert.equal(pending.get('automatic'), true);
    const support = await db.doc(`support_reports/subscription_${purchaseId}`).get();
    assert.equal(support.get('status'), 'AUTO_APPROVED');
    assert.equal(support.get('adminOnly'), true);
    assert.equal(support.get('tag'), 'SUSCRIPCION');
    assert.equal((await db.doc(`users/${owner.uid}/messages/subscription_pending_${purchaseId}`).get()).exists, false);
    const duplicate = await call('PURCHASE', purchaseId, {plan: 'MONTHLY', currency: 'BLUE'});
    assert.equal(duplicate.replay, true);
    assert.equal((await ref.get()).get('blueEssence'), before.blueEssence - 100);
    await call('PREMIUM_RESOLVE', 'premium_monthly_blue_approval', {subscriptionId: purchaseId, approved: true}, admin);
    const approved = (await ref.get()).data();
    assert.equal(approved.premiumUntil, old + 30 * 86400000);
    assert.equal(approved.blueEssence, before.blueEssence - 100);
    assert.equal((await db.doc(`pending_premium_subscriptions/${purchaseId}`).get()).get('status'), 'APPROVED');
    assert.equal((await db.doc(`pending_premium_subscriptions/${purchaseId}`).get()).get('essenceDebited'), true);
    assert.equal((await db.doc(`support_reports/subscription_${purchaseId}`).get()).get('status'), 'AUTO_APPROVED');
    const resultMessage = await db.doc(`users/${owner.uid}/messages/subscription_result_${purchaseId}`).get();
    assert.equal(resultMessage.get('status'), 'APPROVED');
    assert.equal(resultMessage.get('tag'), 'GENERAL');
    await call('PREMIUM_RESOLVE', 'premium_monthly_blue_approval_retry', {subscriptionId: purchaseId, approved: true}, admin);
    assert.equal((await ref.get()).get('blueEssence'), before.blueEssence - 100);
  });
  await test('insufficient Premium balance is rejected without creating a charge', async () => {
    const uid = 'economy-insufficient-premium', ref = db.doc(`users/${uid}`);
    await ref.set({role: 'free', blueEssence: 0, orangeEssence: 0, premiumUntil: 0});
    await assert.rejects(call('PURCHASE', 'premium_insufficient_balance', {plan: 'MONTHLY', currency: 'BLUE'}, auth(uid)), /Esencias insuficientes/);
    assert.equal((await ref.get()).get('blueEssence'), 0);
    assert.equal((await db.doc('users/economy-insufficient-premium/economy_operations/premium_insufficient_balance').get()).exists, false);
    assert.equal((await db.doc('pending_premium_subscriptions/premium_insufficient_balance').get()).exists, false);
  });
  await test('a Premium purchase extends an active subscription cumulatively', async () => {
    const uid = 'economy-cumulative-premium', ref = db.doc(`users/${uid}`), now = Date.now();
    const activeUntil = now + 15 * 86400000;
    await ref.set({role: 'free', blueEssence: 550, orangeEssence: 0, premiumUntil: Timestamp.fromMillis(activeUntil)});
    const result = await executeEconomy(db, auth(uid), {
      action: 'PURCHASE', id: 'premium_cumulative_six_months', plan: 'SIX_MONTHS', currency: 'BLUE', language: 'es'
    }, () => now);
    assert.equal(result.status, 'APPROVED');
    assert.equal((await ref.get()).get('blueEssence'), 0);
    assert.equal((await ref.get()).get('premiumUntil'), activeUntil + 180 * 86400000);
    assert.equal((await db.doc('pending_premium_subscriptions/premium_cumulative_six_months').get()).get('status'), 'APPROVED');
  });
  await test('legacy charged Premium requests still refund once on rejection', async () => {
    const uid = 'economy-legacy-premium', ref = db.doc(`users/${uid}`);
    await ref.set({role: 'free', blueEssence: 100, orangeEssence: 91, premiumUntil: 0,
      pendingPremiumSubscriptionId: 'legacy_premium_request'});
    await db.doc('pending_premium_subscriptions/legacy_premium_request').set({
      id: 'legacy_premium_request', userId: uid, userName: 'Legacy', userEmail: 'legacy@test.invalid',
      plan: 'MONTHLY', label: '1 mes', currency: 'ORANGE', cost: 9, days: 30,
      status: 'PENDING', isApproved: false, chargeOnApproval: false, essenceDebited: true,
      supportReportId: 'subscription_legacy_premium_request', createdAtMillis: Date.now()
    });
    await db.doc('premium_subscription_locks/economy-legacy-premium').set({
      userId: uid, subscriptionId: 'legacy_premium_request', status: 'PENDING',
      plan: 'MONTHLY', currency: 'ORANGE', cost: 9, days: 30, chargeOnApproval: false, essenceDebited: true
    });
    await db.doc('support_reports/subscription_legacy_premium_request').set({
      id: 'subscription_legacy_premium_request', subscriptionId: 'legacy_premium_request', userId: uid,
      tag: 'SUSCRIPCION', type: 'SUSCRIPCION', adminOnly: true, status: 'PENDING'
    });
    await executeEconomy(db, admin, {action: 'PREMIUM_RESOLVE', id: 'legacy_reject_resolution',
      subscriptionId: 'legacy_premium_request', approved: false});
    assert.equal((await ref.get()).get('orangeEssence'), 100);
    assert.equal((await db.doc(`users/${uid}/economy_operations/premium_refund_legacy_premium_request`).get()).get('cost'), 9);
  });
  await test('a legacy uncharged request is activated automatically on retry', async () => {
    const uid = 'economy-legacy-auto', ref = db.doc(`users/${uid}`);
    await ref.set({role: 'free', blueEssence: 100, orangeEssence: 0, premiumUntil: 0,
      pendingPremiumSubscriptionId: 'legacy_auto_request'});
    await db.doc('pending_premium_subscriptions/legacy_auto_request').set({
      id: 'legacy_auto_request', userId: uid, userName: 'Legacy Auto', userEmail: 'legacy-auto@test.invalid',
      plan: 'MONTHLY', label: '1 mes', currency: 'BLUE', cost: 100, days: 30,
      status: 'PENDING', isApproved: false, chargeOnApproval: true, essenceDebited: false,
      supportReportId: 'subscription_legacy_auto_request', createdAtMillis: Date.now()
    });
    await db.doc('premium_subscription_locks/economy-legacy-auto').set({
      userId: uid, subscriptionId: 'legacy_auto_request', status: 'PENDING',
      plan: 'MONTHLY', currency: 'BLUE', cost: 100, days: 30, chargeOnApproval: true, essenceDebited: false
    });
    const result = await executeEconomy(db, auth(uid), {action: 'PURCHASE', id: 'legacy_auto_retry', plan: 'MONTHLY', currency: 'BLUE', language: 'es'});
    assert.equal(result.automatic, true);
    assert.equal((await ref.get()).get('blueEssence'), 0);
    assert.equal((await ref.get()).get('premiumUntil') > Date.now(), true);
    assert.equal((await db.doc('pending_premium_subscriptions/legacy_auto_request').get()).get('status'), 'APPROVED');
  });
  await test('retry is idempotent and a changed payload cannot reuse its identifier', async () => {
    const id = 'premium_retry_pending', ref = db.doc(`users/${owner.uid}`), before = (await ref.get()).data();
    await call('PURCHASE', id, {plan: 'MONTHLY', currency: 'BLUE'});
    const pending = (await ref.get()).data();
    assert.equal(pending.blueEssence, before.blueEssence - 100);
    await call('PURCHASE', id, {plan: 'MONTHLY', currency: 'BLUE'});
    assert.equal((await ref.get()).get('blueEssence'), before.blueEssence - 100);
    await assert.rejects(call('PURCHASE', id, {plan: 'ANNUAL', currency: 'BLUE'}), /identificador/);
  });
  await test('two concurrent purchases cannot overdraw', async () => {
    await db.doc('users/economy-poor').set({role: 'free', orangeEssence: 10});
    const outcomes = await Promise.allSettled(['one', 'two'].map(id => call('PURCHASE', `concurrent_${id}`, {plan: 'MONTHLY', currency: 'ORANGE'}, auth('economy-poor'))));
    assert.equal(outcomes.filter(r => r.status === 'fulfilled').length, 1);
    assert.equal(outcomes.filter(r => r.status === 'rejected').length, 1);
    assert.equal((await db.doc('users/economy-poor').get()).get('orangeEssence'), 1);
  });
  await test('the server transaction uses the current balance at purchase time', async () => {
    const uid = 'economy-balance-race', ref = db.doc(`users/${uid}`);
    await ref.set({role: 'free', blueEssence: 100, orangeEssence: 0, premiumUntil: 0});
    const result = await executeEconomy(db, auth(uid), {action: 'PURCHASE', id: 'balance_race_request', plan: 'MONTHLY', currency: 'BLUE', language: 'es'});
    assert.equal(result.status, 'APPROVED');
    assert.equal(result.automatic, true);
    assert.equal((await ref.get()).get('premiumUntil') > Date.now(), true);
    assert.equal((await ref.get()).get('blueEssence'), 0);
  });
  const destination = {amount: 10, network: 'ERC20', wallet: '0x1111111111111111111111111111111111111111', binanceEmail: '', expectedFee: 5};
  await test('retired redemption rejects old clients without debiting', async () => {
    const before = (await db.doc(`users/${owner.uid}`).get()).get('orangeEssence');
    await assert.rejects(call('REDEEM', 'cash_server_ten', destination), /ya no está disponible/);
    assert.equal((await db.doc(`users/${owner.uid}`).get()).get('orangeEssence'), before);
    // Existing liability fixture: retiring new requests must not prevent a legacy refund.
    await db.doc('cash_redemptions/cash_server_ten').set({userId:owner.uid, status:'PENDING', amount:10, fee:5, totalCost:15});
    await db.doc(`users/${owner.uid}/subscription_history/cash_server_ten`).set({status:'Pendiente'});
  });
  await test('forged admin fields cannot resolve or credit balances', async () => {
    await db.doc(`users/${other.uid}`).update({admin: true, role: 'admin', rankBorder: 'ADMIN'});
    await assert.rejects(call('RESOLVE', 'fake_resolution', {redemptionId: 'cash_server_ten', paid: false}, other), /permisos/);
    await assert.rejects(call('ADJUST', 'fake_adjustment', {uid: owner.uid, amount: 100, currency: 'ORANGE', addition: true, notify: false}, other), /permisos/);
    await assert.rejects(executeEconomy(db, null, {action: 'CLEANUP', id: 'cleanup_guest'}), /sesión/);
  });
  await test('concurrent rejection refunds exactly once and cannot become paid afterwards', async () => {
    const ref = db.doc(`users/${owner.uid}`), before = (await ref.get()).get('orangeEssence');
    await Promise.all(['one', 'two'].map(id => call('RESOLVE', `resolution_${id}`, {redemptionId: 'cash_server_ten', paid: false}, admin)));
    assert.equal((await ref.get()).get('orangeEssence'), before + 15);
    await assert.rejects(call('RESOLVE', 'resolution_paid', {redemptionId: 'cash_server_ten', paid: true}, admin), /pendiente/);
    assert.equal((await db.doc(`users/${owner.uid}/subscription_history/cash_server_ten`).get()).get('status'), 'Rechazado y reembolsado');
  });
  await test('only a signed administrator can redeem; profile roles and flags never debit', async () => {
    const ref=db.doc(`users/${other.uid}`), before=(await ref.get()).data();
    for (const role of ['admin','moderador','streamer','creador','creador_lvl2','creador_lvl3','creador_lvl4','creador_lvl5','premium','free']) {
      await ref.update({role,admin:true,secondaryRole:'admin'});
      await assert.rejects(call('REDEEM', `denied_cash_${role}`, destination, other), /permisos/);
      assert.equal((await ref.get()).get('orangeEssence'),before.orangeEssence);
    }
  });
  await test('a delayed legacy role command cannot overwrite a newer direct assignment', async()=>{
    const ref=db.doc(`users/${other.uid}`);
    await ref.update({role:'free',last_role_update:Timestamp.fromMillis(Date.now())});
    await assert.rejects(executeEconomy(db,admin,{action:'ROLE',id:'stale_role_226',uid:other.uid,role:'creador'},Date.now,{requestedAtMillis:Date.now()-60000}), /reciente/);
    assert.equal((await ref.get()).get('role'),'free');
  });
  await test('server-owned fees reject a stale quote without debiting', async () => {
    await db.doc('app_config/binance_fees').set({ERC20: 7});
    const before = (await db.doc(`users/${owner.uid}`).get()).get('orangeEssence');
    await assert.rejects(call('REDEEM', 'cash_stale_quote', destination), /ya no está disponible/);
    assert.equal((await db.doc(`users/${owner.uid}`).get()).get('orangeEssence'), before);
    await db.doc('app_config/binance_fees').delete();
  });
  await test('admin adjustment records the actual clipped debit and a notification', async () => {
    await call('ADJUST', 'adjust_server_credit', {uid: 'economy-poor', amount: 25, currency: 'ORANGE', addition: true, notify: true, title: 'Ajuste', customBody: ''}, admin);
    const message = await db.doc('users/economy-poor/messages/adjust_server_credit').get();
    assert.equal(message.get('panel'), 'INBOX');
    assert.equal(message.get('isRead'), false);
    assert.equal(message.get('timestampMillis') > 0, true);
    await call('ADJUST', 'adjust_server_debit', {uid: 'economy-poor', amount: 100, currency: 'ORANGE', addition: false, notify: false, title: '', customBody: ''}, admin);
    assert.equal((await db.doc('users/economy-poor').get()).get('orangeEssence'), 0);
    assert.equal((await db.doc('users/economy-poor/subscription_history/adjust_server_debit').get()).get('amount'), '-26 EN');
  });
  await test('Premium grants preserve both roles and can be revoked only by a claim', async () => {
    const before = (await db.doc(`users/${owner.uid}`).get()).data();
    await call('PREMIUM_GRANT', 'premium_server_gift', {uid: owner.uid, days: 7, extend: true}, admin);
    const after = (await db.doc(`users/${owner.uid}`).get()).data(); assert.equal(after.premiumUntil, before.premiumUntil + 7 * 86400000);
    assert.equal(after.role, before.role); assert.equal(after.secondaryRole, before.secondaryRole);
    await assert.rejects(call('PREMIUM_REMOVE', 'premium_self_remove', {uid: owner.uid}), /permisos/);
  });
  await test('old queued Premium commands cannot overwrite a newer direct change', async () => {
    const ref = db.doc('users/premium-newer');
    const now = Date.now();
    await ref.set({...base, premiumUntil: 0, subscriptionPlan: 'FREE', lastPremiumChangedAt: Timestamp.fromMillis(now)});
    for (const action of ['PREMIUM_GRANT', 'PREMIUM_REMOVE']) {
      await assert.rejects(executeEconomy(db, admin, {action, id: `old_${action}`, uid: 'premium-newer', ...(action === 'PREMIUM_GRANT' ? {days: 7, extend: true} : {})}, Date.now, {requestedAtMillis: now - 60000}), /reciente/);
    }
    assert.equal((await ref.get()).get('premiumUntil'), 0);
  });
  await test('removing Premium resets premium and moderator to free while preserving other roles', async () => {
    const expires = Timestamp.fromMillis(Date.now() + 30 * 86400000);
    await assert.rejects(call('PREMIUM_REMOVE', 'premium_remove_admin', {uid: admin.uid}, admin), /vitalicio/);
    assert.equal((await db.doc(`users/${admin.uid}`).get()).get('role'), 'admin');
    await db.doc('users/premium-removal-premium').set({...base, role: 'premium', secondaryRole: '', premiumUntil: expires});
    await call('PREMIUM_REMOVE', 'premium_remove_primary', {uid: 'premium-removal-premium'}, admin);
    let account = (await db.doc('users/premium-removal-premium').get()).data();
    assert.equal(account.role, 'free'); assert.equal(account.premiumUntil, 0); assert.equal(account.subscriptionPlan, 'FREE');
    await db.doc('users/premium-removal-moderator').set({...base, role: 'moderador', secondaryRole: 'moderador', premiumUntil: expires});
    await call('PREMIUM_REMOVE', 'premium_remove_moderator', {uid: 'premium-removal-moderator'}, admin);
    account = (await db.doc('users/premium-removal-moderator').get()).data();
    assert.equal(account.role, 'free'); assert.equal(account.secondaryRole, ''); assert.equal(account.premiumUntil, 0);
    await db.doc('users/premium-removal-creator').set({...base, role: 'creador', secondaryRole: 'streamer', premiumUntil: expires});
    await call('PREMIUM_REMOVE', 'premium_remove_creator', {uid: 'premium-removal-creator'}, admin);
    account = (await db.doc('users/premium-removal-creator').get()).data();
    assert.equal(account.role, 'creador'); assert.equal(account.secondaryRole, 'streamer'); assert.equal(account.premiumUntil, 0);
    await db.doc('users/premium-removal-secondary-moderator').set({...base, role: 'creador', secondaryRole: 'moderador', premiumUntil: expires});
    await call('PREMIUM_REMOVE', 'premium_remove_secondary_moderator', {uid: 'premium-removal-secondary-moderator'}, admin);
    account = (await db.doc('users/premium-removal-secondary-moderator').get()).data();
    assert.equal(account.role, 'creador'); assert.equal(account.secondaryRole, ''); assert.equal(account.premiumUntil, 0);
  });
  await test('deletion and suspension block financial operations without recreating accounts', async () => {
    await db.doc(`account_deletions/${owner.uid}`).set({status: 'PENDING'});
    await assert.rejects(call('PURCHASE', 'cash_deleted_user', {plan:'MONTHLY',currency:'BLUE'}), /eliminación/);
    await db.doc(`account_deletions/${owner.uid}`).delete(); await db.doc(`users/${owner.uid}`).update({banned: true});
    await assert.rejects(call('PURCHASE', 'cash_banned_user', {plan:'MONTHLY',currency:'BLUE'}), /suspendida/);
    await call('ROLE', 'role_unban_user', {uid: owner.uid, role: 'creador'}, admin);
    assert.equal((await db.doc(`users/${owner.uid}`).get()).get('banned'), false);
  });
  await test('creator payment credits once and no membership is cached before a charge', async () => {
    await db.doc('users/economy-creator').set({role: 'creador', orangeEssence: 0});
    const before = (await db.doc(`users/${owner.uid}`).get()).get('orangeEssence');
    await Promise.all(['one', 'two'].map(id => call('SUBSCRIBE', `subscribe_${id}`, {creatorUid: 'economy-creator'})));
    assert.equal((await db.doc(`users/${owner.uid}`).get()).get('orangeEssence'), before - 5);
    assert.equal((await db.doc('users/economy-creator').get()).get('orangeEssence'), 2);
    await call('UNSUBSCRIBE', 'unsubscribe_creator', {creatorUid: 'economy-creator'});
    assert.equal((await db.doc('users/economy-creator').get()).get('creatorSubscriberCount'), 0);
  });
  await test('sponsor submission has one server-priced debit and rejects invented prices', async () => {
    await db.doc(`users/${owner.uid}`).update({secondaryRole: 'patrocinador'});
    const notice = {title: 'Anuncio', content: 'Contenido', videoUrl: '', expandedImageUrl: '', externalUrl: '', durationValue: 1, durationUnit: 'day'};
    await assert.rejects(call('SPONSOR', 'sponsor_zero_price', {notice, expectedCost: 0}), /costo/);
    await call('SPONSOR', 'sponsor_valid_price', {notice, expectedCost: 25});
    assert.equal((await db.doc('pending_sponsor_ads/sponsor_valid_price').get()).get('chargedEssence'), 25);
  });
  await test('private sponsor media is published only after an authorized approval', async () => {
    const id='private_video_approval';
    const videoUrl=`gs://wild-rift-drafting.firebasestorage.app/notice_videos/${owner.uid}/security-video.mp4`;
    const notice={title:'Video',content:'Contenido',videoUrl,expandedImageUrl:'',externalUrl:'',durationValue:1,durationUnit:'day'};
    // Price changes with the number of active ads; the existing policy remains authoritative.
    const {sponsorPrice}=await import('../policy.mjs');
    const registry=(await db.doc('system_config/app_notices').get()).data() ?? {};
    const active=(registry.notices ?? []).filter(n=>n.isApproved && n.isEnabled && n.expiresAtMillis>Date.now()).length;
    await call('SPONSOR',id,{notice,expectedCost:sponsorPrice(notice,active).cost});
    assert.equal((await db.doc('published_media/security-video.mp4').get()).exists,false);
    await call('SPONSOR_RESOLVE','approve_private_video',{sponsorId:id,approved:true},admin);
    assert.deepEqual((await db.doc('published_media/security-video.mp4').get()).data(),{ownerUid:owner.uid,noticeId:id});
  });
  await test('signed administrator can create and publish a sponsor without a secondary role', async () => {
    const id = 'admin_sponsor_submission';
    const notice = {title: 'Anuncio administrativo', content: 'Contenido administrativo', videoUrl: '', expandedImageUrl: '', externalUrl: '', durationValue: 1, durationUnit: 'day'};
    const before = (await db.doc(`users/${admin.uid}`).get()).get('blueEssence');
    await call('SPONSOR', id, {notice, expectedCost: 25}, admin);
    assert.equal((await db.doc(`pending_sponsor_ads/${id}`).get()).get('userId'), admin.uid);
    assert.equal((await db.doc(`users/${admin.uid}`).get()).get('blueEssence'), before - 25);
    await call('SPONSOR_RESOLVE', 'admin_sponsor_approval', {sponsorId: id, approved: true}, admin);
    const approved = await db.doc(`pending_sponsor_ads/${id}`).get();
    assert.equal(approved.get('isApproved'), true);
    assert.ok((await db.doc('system_config/app_notices').get()).get('notices').some(n => n.id === id));
    const publicAd = await db.doc(`app_notices/${id}`).get();
    assert.equal(publicAd.exists, true);
    assert.equal(publicAd.get('tag'), 'PUBLICIDAD');
    assert.equal(publicAd.get('sponsorEmail'), undefined);
    const registry = await db.doc('system_config/app_notices').get();
    await db.doc('system_config/app_notices').update({notices: (registry.get('notices') ?? []).filter(n => n.id !== id)});
    await db.doc(`app_notices/${id}`).delete();
    await db.doc(`pending_sponsor_ads/${id}`).delete();
  });
  await test('an unaccepted sponsor receives exactly one refund after seven server days', async () => {
    const now = Date.now(), profile = db.doc(`users/${owner.uid}`), before = (await profile.get()).get('blueEssence');
    await db.doc('pending_sponsor_ads/sponsor_valid_price').update({createdAt: now - 7 * 86400000 - 1000});
    await db.doc('pending_sponsor_ads/legacy_untrusted_budget').set({userId: owner.uid, isApproved: false, createdAt: now - 8 * 86400000, chargedEssence: 100000});
    await Promise.all([maintainEconomy(db, now), maintainEconomy(db, now)]);
    assert.equal((await profile.get()).get('blueEssence'), before + 25);
    assert.equal((await db.doc('pending_sponsor_ads/sponsor_valid_price').get()).get('status'), 'REFUNDED');
    assert.equal((await db.doc(`users/${owner.uid}/subscription_history/sponsor_refund_sponsor_valid_price`).get()).get('amount'), '+25 EA');
    await maintainEconomy(db, now + 1); assert.equal((await profile.get()).get('blueEssence'), before + 25);
  });
  await test('explicit rejection refunds the charged blue essence exactly once', async () => {
    const now = Date.now(), profile = db.doc(`users/${owner.uid}`), before = (await profile.get()).get('blueEssence');
    const id = 'sponsor_rejected_history';
    await db.doc(`pending_sponsor_ads/${id}`).set({userId:owner.uid,status:'REJECTED',isApproved:false,isEnabled:false,
      createdAt:now - 8 * 86400000,chargedEssence:27});
    await profile.collection('economy_operations').doc(id).set({kind:'SPONSOR',cost:27});
    await db.doc(`pending_sponsor_ads/${id}`).update({status:'PENDING'});
    await db.doc(`app_notices/${id}`).set({id,title:'Retirar',tag:'PUBLICIDAD',isApproved:true,isEnabled:true});
    const source = db.doc(`economy_requests/${owner.uid}~${id}`);
    await source.set({userId:owner.uid, operationId:id, status:'REVIEW', payload:{action:'SPONSOR',id}});
    await call('SPONSOR_RESOLVE', 'sponsor_reject_history_resolve', {sponsorId:id, approved:false}, admin);
    assert.equal((await source.get()).get('status'), 'COMPLETED');
    assert.equal((await db.doc(`economy_results/${owner.uid}~${id}`).get()).get('result.approved'), false);
    assert.equal((await db.doc(`pending_sponsor_ads/${id}`).get()).get('status'),'REJECTED');
    assert.equal((await db.doc(`app_notices/${id}`).get()).exists,false);
    assert.ok((await db.doc(`pending_sponsor_ads/${id}`).get()).get('refundedAtMillis'));
    assert.equal((await profile.get()).get('blueEssence'),before + 27);
    assert.equal((await profile.collection('economy_operations').doc(`sponsor_refund_${id}`).get()).get('cost'),27);
    const retry = await call('SPONSOR_RESOLVE', 'sponsor_reject_history_retry', {sponsorId:id, approved:false}, admin);
    assert.equal(retry.ok, true); // Repeating the same settlement is idempotent and must not refund twice.
    assert.equal((await profile.get()).get('blueEssence'),before + 27);
  });
  await test('retention removes expired resolved requests and preserves pending money', async () => {
    const now = Date.now();
    await db.doc('cash_redemptions/cash_server_ten').update({historyDeleteAtMillis: now - 1});
    await db.doc('cash_redemptions/pending_retention_guard').set({userId: owner.uid, status: 'PENDING', historyDeleteAtMillis: now - 1});
    await maintainEconomy(db, now);
    assert.equal((await db.doc('cash_redemptions/cash_server_ten').get()).exists, false);
    assert.equal((await db.doc('cash_redemptions/pending_retention_guard').get()).exists, true);
  });
  const identities = getAuth(app), queueUid='economy-queue-user';
  await identities.createUser({uid:queueUid,email:'queue@test.invalid',password:'Isolated-test-password-123'});
  await db.doc(`users/${queueUid}`).set({role:'free',blueEssence:500,orangeEssence:100});
  const queueRef=db.doc(`economy_requests/${queueUid}`);
  const queued=(id,fields={})=>({userId:queueUid,operationId:id,authTime:Math.floor(Date.now()/1000),status:'PENDING',schema:2,
    createdAt:Timestamp.now(),payload:{action:'PURCHASE',id,plan:'MONTHLY',currency:'BLUE',...fields}});
  const sponsorUid = 'economy-sponsor-user';
  await identities.createUser({uid:sponsorUid,email:'sponsor@test.invalid',password:'Isolated-test-password-123'});
  await db.doc(`users/${sponsorUid}`).set({role:'free',secondaryRole:'patrocinador',blueEssence:100,orangeEssence:0});
  await test('independent sponsor queue entries both reach moderation', async () => {
    const notice = {title:'Anuncio de prueba', content:'Contenido de prueba', videoUrl:'', expandedImageUrl:'', externalUrl:'', durationValue:1, durationUnit:'day'};
    for (const id of ['sponsor_queue_01', 'sponsor_queue_02']) {
      await db.doc(`economy_requests/${id}`).set({userId:sponsorUid, operationId:id, authTime:Math.floor(Date.now()/1000), status:'PENDING', schema:2,
        createdAt:Timestamp.now(), payload:{action:'SPONSOR', id, notice, expectedCost:25}});
    }
    await processQueue(db, identities);
    assert.equal((await db.doc('pending_sponsor_ads/sponsor_queue_01').get()).get('isApproved'), false);
    assert.equal((await db.doc('pending_sponsor_ads/sponsor_queue_02').get()).get('isApproved'), false);
    assert.equal((await db.doc(`users/${sponsorUid}`).get()).get('blueEssence'), 50);
  });
  await test('concurrent rejection of an uncharged queued sponsor never debits or invents a refund', async () => {
    const id='sponsor_queued_review', ref=db.doc(`economy_requests/${sponsorUid}~${id}`);
    const notice={title:'Review queue',content:'Queued content',videoUrl:'',expandedImageUrl:'',externalUrl:'',durationValue:1,durationUnit:'day'};
    await ref.set({userId:sponsorUid,operationId:id,authTime:Math.floor(Date.now()/1000),status:'REVIEW',schema:2,createdAt:Timestamp.now(),payload:{action:'SPONSOR',id,notice,expectedCost:25}});
    const profile=db.doc(`users/${sponsorUid}`), before=(await profile.get()).get('blueEssence');
    const request={action:'SPONSOR_RESOLVE',id:'queued_review_reject',sponsorId:id,approved:false,queuedRequestId:ref.id};
    await assert.rejects(executeEconomy(db,other,request,Date.now,{identities}), /permisos/);
    await Promise.all([1,2].map(()=>executeEconomy(db,admin,request,Date.now,{identities})));
    assert.equal((await profile.get()).get('blueEssence'),before);
    assert.equal((await db.doc(`pending_sponsor_ads/${id}`).get()).exists,false);
    assert.equal((await profile.collection('economy_operations').doc(`sponsor_refund_${id}`).get()).exists,false);
    assert.equal((await ref.get()).get('status'),'FAILED');
    await assert.rejects(executeEconomy(db,auth(sponsorUid),(await ref.get()).get('payload')), /rechazada/);
    await processQueue(db,identities,{manualReview:true});
    assert.equal((await profile.get()).get('blueEssence'),before);
  });
  await test('concurrent private workers execute one automatic purchase and preserve a private result',async()=>{
    await queueRef.set(queued('queue_concurrent_01'));
    await Promise.all([processQueue(db,identities),processQueue(db,identities)]);
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),400);
    assert.equal((await queueRef.get()).get('status'),'COMPLETED');
    assert.equal((await db.doc(`economy_results/${queueUid}~queue_concurrent_01`).get()).get('result.ok'),true);
    await executeEconomy(db,admin,{action:'PREMIUM_RESOLVE',id:'queue_concurrent_approval',subscriptionId:'queue_concurrent_01',approved:true});
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),400);
  });
  await test('approval publishes a queued advertisement with exactly one charge on retry', async () => {
    const id='sponsor_queue_approval', ref=db.doc(`economy_requests/${sponsorUid}~${id}`);
    const notice={title:'Queued approval',content:'Queued content',videoUrl:'',expandedImageUrl:'',externalUrl:'',durationValue:1,durationUnit:'day'};
    await ref.set({userId:sponsorUid,operationId:id,authTime:Math.floor(Date.now()/1000),status:'PENDING',schema:2,createdAt:Timestamp.now(),payload:{action:'SPONSOR',id,notice,expectedCost:25}});
    const profile=db.doc(`users/${sponsorUid}`), before=(await profile.get()).get('blueEssence');
    const request={action:'SPONSOR_RESOLVE',id:'queued_review_approve',sponsorId:id,approved:true,queuedRequestId:ref.id};
    await assert.rejects(executeEconomy(db,auth(sponsorUid),request,Date.now,{identities}), /permisos/);
    await executeEconomy(db,admin,request,Date.now,{identities});
    await executeEconomy(db,admin,request,Date.now,{identities});
    assert.equal((await profile.get()).get('blueEssence'),before-25);
    assert.equal((await db.doc(`pending_sponsor_ads/${id}`).get()).get('isApproved'),true);
    assert.ok((await db.doc('system_config/app_notices').get()).get('notices').some(n=>n.id===id));
    assert.equal((await db.doc(`app_notices/${id}`).get()).exists,true);
  });
  await test('an interrupted worker recovers an expired lease without a second automatic charge',async()=>{
    const request=queued('queue_lost_commit_01');
    await executeEconomy(db,auth(queueUid),request.payload);
    await queueRef.set({...request,status:'PROCESSING',lease:'lost-worker',leaseUntil:Date.now()-1});
    await processQueue(db,identities);
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),300);
    assert.equal((await queueRef.get()).get('status'),'COMPLETED');
    await executeEconomy(db,admin,{action:'PREMIUM_RESOLVE',id:'queue_lost_commit_approval',subscriptionId:'queue_lost_commit_01',approved:true});
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),300);
  });
  await test('transient failures recover the same automatic purchase',async()=>{
    const before=(await db.doc(`users/${queueUid}`).get()).get('blueEssence');
    await queueRef.set(queued('queue_transient_01'));
    let now=Date.now();
    await processQueue(db,{getUser:async()=>{throw new Error('temporary service error');}},{clock:()=>now});
    assert.equal((await queueRef.get()).get('status'),'PROCESSING');
    now=(await queueRef.get()).get('leaseUntil')+1;
    await processQueue(db,identities,{clock:()=>now});
    assert.equal((await queueRef.get()).get('status'),'COMPLETED');
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),before-100);
  });
  await test('repeated unconfirmed failures recover automatically without duplicating a charge',async()=>{
    const before=(await db.doc(`users/${queueUid}`).get()).get('blueEssence');
    await queueRef.set(queued('queue_review_01'));
    let now=Date.now();
    const unavailable={getUser:async()=>{throw new Error('unconfirmed response');}};
    for(let attempt=1;attempt<=8;attempt++) {
      await processQueue(db,unavailable,{clock:()=>now});
      const current=(await queueRef.get()).data();
      assert.equal(current.attempts,attempt);
      now=(current.leaseUntil ?? now)+1;
    }
    assert.equal((await queueRef.get()).get('status'),'REVIEW');
    await processQueue(db,identities,{clock:()=>now+86400000});
    assert.equal((await queueRef.get()).get('status'),'REVIEW');
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),before);
    await processQueue(db,identities,{clock:()=>now+86400000,manualReview:true});
    assert.equal((await queueRef.get()).get('status'),'COMPLETED');
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),before-100);
  });
  await test('queue recovery recognizes an earlier automatic purchase without charging twice',async()=>{
    const request=queued('queue_review_committed_01');
    const before=(await db.doc(`users/${queueUid}`).get()).get('blueEssence');
    await executeEconomy(db,auth(queueUid),request.payload);
    await queueRef.set({...request,status:'REVIEW',attempts:8,reviewReason:'UNCONFIRMED'});
    await processQueue(db,identities,{manualReview:true});
    assert.equal((await queueRef.get()).get('status'),'COMPLETED');
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),before-100);
  });
  await test('a queued document cannot grant admin authority; current Auth claims govern execution',async()=>{
    const before=(await db.doc(`users/${queueUid}`).get()).get('blueEssence');
    await db.doc(`users/${queueUid}`).update({role:'admin',admin:true});
    await queueRef.set(queued('queue_forged_admin_01',{action:'ADJUST',uid:queueUid,amount:500,currency:'BLUE',addition:true,notify:false}));
    await processQueue(db,identities);
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),before);
    assert.equal((await queueRef.get()).get('status'),'FAILED');
    await identities.setCustomUserClaims(queueUid,{admin:true});
    const request=queued('queue_revoked_admin_01',{action:'ADJUST',uid:queueUid,amount:500,currency:'BLUE',addition:true,notify:false});
    delete request.payload.plan;
    await queueRef.set(request);await identities.setCustomUserClaims(queueUid,{});
    await processQueue(db,identities);
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),before);
    assert.equal((await queueRef.get()).get('error.code'),'permission-denied');
  });
  await test('disabled accounts and revoked sessions cannot execute queued payments',async()=>{
    const before=(await db.doc(`users/${queueUid}`).get()).get('blueEssence');
    await identities.updateUser(queueUid,{disabled:true});
    await queueRef.set(queued('queue_disabled_01'));await processQueue(db,identities);
    assert.equal((await queueRef.get()).get('error.code'),'unauthenticated');
    await identities.updateUser(queueUid,{disabled:false});
    await queueRef.set(queued('queue_revoked_session_01'));
    const revoked={getUser:async uid=>({...await identities.getUser(uid),tokensValidAfterTime:new Date(Date.now()+60000).toUTCString()})};
    await processQueue(db,revoked);
    assert.equal((await queueRef.get()).get('error.code'),'unauthenticated');
    assert.equal((await db.doc(`users/${queueUid}`).get()).get('blueEssence'),before);
  });
  await test('temporary results expire without deleting the durable receipt or pending request',async()=>{
    const result=db.doc(`economy_results/${queueUid}~queue_concurrent_01`);
    await result.update({expiresAtMillis:Date.now()-1});
    await queueRef.set(queued('queue_retention_guard_01'));
    await maintainEconomy(db);
    assert.equal((await result.get()).exists,false);
    assert.equal((await db.doc(`users/${queueUid}/subscription_history/queue_concurrent_01`).get()).exists,true);
    assert.equal((await queueRef.get()).get('status'),'PENDING');
    await queueRef.delete();
  });
  await identities.deleteUser(queueUid);
  console.log(`PASS ${passed} server economy integration cases`);
} finally { await deleteApp(app); }
