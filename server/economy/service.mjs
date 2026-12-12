import {createHash} from 'node:crypto';
import {FieldValue} from 'firebase-admin/firestore';
import {getAuth} from 'firebase-admin/auth';
import {allowedAccount, balance, cashRedemption, deadline, ensure, essenceProduct, fingerprint, hasSponsorRole, integer, premiumPurchase, sponsorPrice, validateInput, DAY} from './policy.mjs';
import {consumeEssencePurchase, verifyEssencePurchase} from './google-play.mjs';

const serverTime = () => FieldValue.serverTimestamp();
const adminActions = new Set(['REDEEM', 'RESOLVE', 'SPONSOR_RESOLVE', 'ADJUST', 'PREMIUM_GRANT', 'PREMIUM_REMOVE', 'ROLE', 'CLEANUP']);
const PREMIUM_PENDING_STATUSES = new Set(['PENDING', 'PROCESSING', 'REVIEW']);
const isPremiumPendingStatus = status => PREMIUM_PENDING_STATUSES.has(String(status ?? '').toUpperCase());
const receipt = (id, now, source, planName, amount, status = 'Completado', days = 0) => ({id, timestamp: now, durationMillis: days * DAY, source, planName, amount, status});
function visible(account, uid) {
  return {uid, role: account.role ?? 'free', secondaryRole: account.secondaryRole ?? '', blueEssence: balance(account, 'BLUE'), orangeEssence: balance(account, 'ORANGE'), premiumUntil: deadline(account.premiumUntil), subscriptionPlan: account.subscriptionPlan ?? ''};
}
function purchaseTokenHash(token) {
  return createHash('sha256').update(token).digest('hex');
}
async function executeEssencePurchase(db, auth, input, now, digest) {
  const product = essenceProduct(input.productId);
  const uid = auth.uid;
  const packageName = input.packageName;
  const tokenHash = purchaseTokenHash(input.purchaseToken);
  const purchaseRef = db.doc(`google_play_purchases/${tokenHash}`);
  let purchase;
  try {
    purchase = await verifyEssencePurchase({packageName, productId: input.productId, purchaseToken: input.purchaseToken});
  } catch (error) {
    // A repeated callback can arrive after Google has already consumed the
    // token. The idempotency record is the trusted source in that case.
    const stored = await purchaseRef.get();
    if (!stored.exists || stored.get('userId') !== uid) throw error;
    const profileSnapshot = await db.doc(`users/${uid}`).get();
    const deletionSnapshot = await db.doc(`account_deletions/${uid}`).get();
    const account = profileSnapshot.data();
    allowedAccount(account, deletionSnapshot.data());
    return {ok: true, account: visible(account, uid), replay: true, verificationPending: true};
  }
  ensure(purchase.productId === undefined || purchase.productId === input.productId,
    'failed-precondition', 'La compra no corresponde al producto solicitado');
  ensure(Number(purchase.purchaseState) === 0, 'failed-precondition', 'La compra de Google Play no está completada');
  if (Number(purchase.consumptionState) === 1) {
    const stored = await purchaseRef.get();
    if (stored.exists && stored.get('userId') === uid) {
      const profileSnapshot = await db.doc(`users/${uid}`).get();
      const deletionSnapshot = await db.doc(`account_deletions/${uid}`).get();
      const account = profileSnapshot.data();
      allowedAccount(account, deletionSnapshot.data());
      return {ok: true, account: visible(account, uid), replay: true};
    }
    ensure(false, 'already-exists', 'La compra de Google Play ya fue consumida');
  }

  const operationRef = db.doc(`users/${uid}/economy_operations/${input.id}`);
  const historyRef = db.doc(`users/${uid}/subscription_history/${input.id}`);
  const settlement = await db.runTransaction(async tx => {
    const profile = db.doc(`users/${uid}`);
    const accountDoc = await tx.get(profile);
    const deletionDoc = await tx.get(db.doc(`account_deletions/${uid}`));
    const existingPurchase = await tx.get(purchaseRef);
    const previous = await tx.get(operationRef);
    const account = accountDoc.data();
    allowedAccount(account, deletionDoc.data());
    if (previous.exists) {
      ensure(previous.get('fingerprint') === digest && previous.get('actorUid') === auth.uid,
        'already-exists', 'El identificador ya pertenece a otra operación');
      return {ok: true, account: visible(account, uid), replay: true, shouldConsume: false};
    }
    if (existingPurchase.exists) {
      ensure(existingPurchase.get('userId') === uid, 'already-exists', 'La compra ya pertenece a otra cuenta');
      return {
        ok: true,
        account: visible(account, uid),
        replay: true,
        shouldConsume: existingPurchase.get('status') !== 'CONSUMED'
      };
    }
    const field = product.currency === 'BLUE' ? 'blueEssence' : 'orangeEssence';
    const abbreviation = product.currency === 'BLUE' ? 'EA' : 'EN';
    const amount = integer(balance(account, product.currency) + product.amount);
    const record = receipt(input.id, now, 'GOOGLE_PLAY_ESSENCE', `Compra de ${product.label}`, `+${product.amount} ${abbreviation}`);
    const metadata = {
      kind: 'GOOGLE_PLAY_ESSENCE', productId: input.productId, currency: product.currency,
      amount: product.amount, orderId: purchase.orderId ?? '', purchaseTokenHash: tokenHash
    };
    tx.update(profile, {[field]: amount, lastEconomyOperation: input.id});
    tx.create(operationRef, {id: input.id, userId: uid, actorUid: auth.uid, action: input.action,
      fingerprint: digest, timestamp: now, createdAt: serverTime(), receipt: record, ...metadata});
    tx.create(historyRef, record);
    tx.create(purchaseRef, {purchaseTokenHash: tokenHash, productId: input.productId, packageName,
      userId: uid, operationId: input.id, orderId: purchase.orderId ?? '', currency: product.currency,
      amount: product.amount, status: 'GRANTED_PENDING_CONSUME', createdAt: serverTime(), timestamp: now});
    return {ok: true, account: visible({...account, [field]: amount}, uid), replay: false, shouldConsume: true};
  });
  if (settlement.shouldConsume) {
    try {
      await consumeEssencePurchase({packageName, productId: input.productId, purchaseToken: input.purchaseToken});
      await purchaseRef.set({status: 'CONSUMED', consumedAt: serverTime()}, {merge: true});
    } catch (error) {
      console.error('Google Play essence consume pending:', error.code ?? error.message ?? 'unknown');
      await purchaseRef.set({status: 'CONSUME_PENDING', consumeError: String(error.message ?? 'unknown'), lastConsumeAttemptAt: serverTime()}, {merge: true});
    }
  }
  const {shouldConsume, ...result} = settlement;
  return result;
}

/**
 * Premium purchases are settled atomically. The old flow created a pending
 * administrator request and charged only after a second decision; that made
 * repeated taps look harmless while the request was waiting in the queue.
 * This transaction validates the current server price and balance, debits the
 * selected essence and extends Premium together. The operation id, lock and
 * receipt make retries safe without requiring the administration app.
 */
async function executePremiumPurchase(db, auth, input, now, digest) {
  const uid = auth.uid;
  const profile = db.doc(`users/${uid}`);
  const operation = profile.collection('economy_operations').doc(input.id);
  const history = profile.collection('subscription_history').doc(input.id);
  const lockRef = db.doc(`premium_subscription_locks/${uid}`);
  return db.runTransaction(async tx => {
    const accountSnapshot = await tx.get(profile);
    const deletionSnapshot = await tx.get(db.doc(`account_deletions/${uid}`));
    const operationSnapshot = await tx.get(operation);
    const historySnapshot = await tx.get(history);
    const lockSnapshot = await tx.get(lockRef);
    const account = accountSnapshot.data();
    allowedAccount(account, deletionSnapshot.data());
    if (operationSnapshot.exists) {
      ensure(operationSnapshot.get('fingerprint') === digest && operationSnapshot.get('actorUid') === auth.uid,
        'already-exists', 'El identificador ya pertenece a otra operación');
      return {ok: true, account: visible(account, uid), replay: true, status: 'APPROVED'};
    }

    const lock = lockSnapshot.data() ?? {};
    const lockedId = typeof lock.subscriptionId === 'string' ? lock.subscriptionId : '';
    const lockedStatus = String(lock.status ?? '').toUpperCase();
    const accountPendingId = typeof account.pendingPremiumSubscriptionId === 'string'
      ? account.pendingPremiumSubscriptionId : '';
    const candidateIds = [...new Set([accountPendingId,
      isPremiumPendingStatus(lockedStatus) ? lockedId : ''].filter(Boolean))];
    const pendingEntries = [];
    for (const candidateId of candidateIds) {
      const pendingRef = db.doc(`pending_premium_subscriptions/${candidateId}`);
      const pendingSnapshot = await tx.get(pendingRef);
      if (pendingSnapshot.exists && isPremiumPendingStatus(pendingSnapshot.get('status'))) {
        pendingEntries.push({id: candidateId, ref: pendingRef, snapshot: pendingSnapshot});
      }
    }
    ensure(pendingEntries.length < 2 || pendingEntries[0].id === pendingEntries[1].id,
      'failed-precondition', 'La cuenta tiene más de una solicitud de suscripción pendiente');
    const pendingEntry = pendingEntries[0];
    const pending = pendingEntry?.snapshot.data() ?? null;
    const subscriptionId = pendingEntry?.id ?? input.id;
    const pendingRef = pendingEntry?.ref ?? db.doc(`pending_premium_subscriptions/${subscriptionId}`);
    const supportReportId = pending?.supportReportId ?? `subscription_${subscriptionId}`;
    const supportRef = db.doc(`support_reports/${supportReportId}`);

    let plan = input.plan;
    let currency = input.currency;
    let label;
    let cost;
    let days;
    let premiumUntil;
    let charged = true;
    if (pending) {
      const pendingPlan = String(pending.plan ?? '').toUpperCase();
      const pendingCurrency = String(pending.currency ?? '').toUpperCase();
      ensure(pendingPlan === input.plan && pendingCurrency === input.currency,
        'already-exists', 'Ya tienes otra compra de Premium en recuperación');
      plan = pendingPlan;
      currency = pendingCurrency;
      label = String(pending.label ?? 'Premium');
      cost = integer(pending.cost, 1);
      days = integer(pending.days, 1, 3650);
      // Requests from the short-lived legacy contract could already have been
      // charged. They are activated here without a second debit.
      charged = !(pending.essenceDebited === true && pending.chargeOnApproval === false);
      if (charged) {
        const result = premiumPurchase(account, plan, currency, now, false);
        label = result.label; cost = result.cost; days = result.days; premiumUntil = result.until;
      } else {
        const validationAccount = {...account,
          [currency === 'BLUE' ? 'blueEssence' : 'orangeEssence']: balance(account, currency) + cost};
        premiumUntil = premiumPurchase(validationAccount, plan, currency, now, false).until;
      }
    } else {
      const result = premiumPurchase(account, plan, currency, now, false);
      label = result.label; cost = result.cost; days = result.days; premiumUntil = result.until;
    }

    const abbreviation = currency === 'BLUE' ? 'EA' : 'EN';
    const language = input.language === 'pt' ? 'pt' : (pending?.language === 'pt' ? 'pt' : 'es');
    const field = currency === 'BLUE' ? 'blueEssence' : 'orangeEssence';
    const remaining = charged ? integer(balance(account, currency) - cost) : balance(account, currency);
    const text = language === 'pt'
      ? `Sua assinatura Premium (${label}) foi ativada automaticamente. ${charged ? `Foram descontadas ${cost} ${abbreviation}.` : 'O pagamento já havia sido registrado.'} O Premium está ativo até ${new Date(premiumUntil).toISOString()}.`
      : `Tu suscripción Premium (${label}) se activó automáticamente. ${charged ? `Se descontaron ${cost} ${abbreviation}.` : 'El pago ya estaba registrado.'} Premium está activo hasta ${new Date(premiumUntil).toISOString()}.`;
    const record = receipt(subscriptionId, now, 'ESSENCE_PURCHASE', `Suscripción Premium ${label}`,
      charged ? `-${cost} ${abbreviation}` : 'Cargo ya registrado', 'Completado', days);
    const updates = {
      [field]: remaining,
      premiumUntil,
      subscriptionPlan: `Suscripción Premium ${label}`,
      pendingPremiumSubscriptionId: FieldValue.delete(),
      lastEconomyOperation: input.id
    };
    const settledPending = {
      ...(pending ?? {}), id: subscriptionId, operationId: subscriptionId, userId: uid,
      userName: pending?.userName ?? account.name ?? 'Usuario', userEmail: pending?.userEmail ?? (auth.token.email ?? ''),
      plan, label, currency, cost, days, status: 'APPROVED', isApproved: true,
      chargeOnApproval: false, billingMode: 'IMMEDIATE', essenceDebited: true,
      resolvedAtMillis: now, resolvedAt: serverTime(), premiumUntil,
      automatic: true, automaticAtMillis: now, requestVersion: 4
    };
    const resultMessage = {
      id: `subscription_result_${subscriptionId}`,
      title: language === 'pt' ? 'Assinatura Premium ativada' : 'Suscripción Premium activada',
      content: text, tag: 'GENERAL', panel: 'INBOX', timestamp: now, timestampMillis: now,
      createdAt: serverTime(), isRead: false, status: 'APPROVED', subscriptionId,
      historyRecord: record
    };
    const supportRecord = {
      id: supportReportId, reportId: supportReportId, subscriptionId, subscriberUid: uid, userId: uid,
      userName: pending?.userName ?? account.name ?? 'Usuario', userEmail: pending?.userEmail ?? (auth.token.email ?? ''),
      title: 'Suscripción Premium activada automáticamente', description: text, content: text,
      tag: 'SUSCRIPCION', type: 'SUSCRIPCION', language, panel: 'FEEDBACK',
      staffVisible: false, adminOnly: true, userCanReply: false, staffRead: true,
      status: 'AUTO_APPROVED', isCompleted: true, premiumDecision: 'AUTO_APPROVED',
      premiumDecisionAtMillis: now, premiumUntil, timestamp: now, createdAt: serverTime(),
      updatedAt: serverTime(), lastMessageAt: serverTime(), adminReply: text,
      lastAdminReply: text, repliedBy: 'Sistema Coach', repliedAt: serverTime(), conversation: []
    };
    const operationData = {
      id: subscriptionId, userId: uid, actorUid: auth.uid, action: 'PURCHASE',
      fingerprint: digest, timestamp: now, createdAt: serverTime(), receipt: record,
      kind: 'PREMIUM_PURCHASE', billingMode: 'IMMEDIATE', plan, currency, cost, days,
      status: 'APPROVED', essenceDebited: true, charged: charged ? cost : 0,
      automatic: true, premiumUntil
    };
    const existingOperationRef = profile.collection('economy_operations').doc(subscriptionId);
    const existingHistoryRef = profile.collection('subscription_history').doc(subscriptionId);
    const existingOperationSnapshot = subscriptionId === input.id ? operationSnapshot : await tx.get(existingOperationRef);
    const existingHistorySnapshot = subscriptionId === input.id ? historySnapshot : await tx.get(existingHistoryRef);

    tx.update(profile, updates);
    tx.set(lockRef, {
      userId: uid, subscriptionId, status: 'APPROVED', plan, currency, cost, days,
      chargeOnApproval: false, essenceDebited: true, automatic: true,
      resolvedAtMillis: now, updatedAtMillis: now, updatedAt: serverTime()
    }, {merge: true});
    tx.set(pendingRef, settledPending, {merge: true});
    tx.set(profile.collection('messages').doc(`subscription_result_${subscriptionId}`), resultMessage, {merge: true});
    tx.set(supportRef, supportRecord, {merge: true});
    if (existingOperationSnapshot.exists) tx.set(existingOperationRef, {...existingOperationSnapshot.data(), ...operationData}, {merge: true});
    else tx.create(existingOperationRef, operationData);
    if (existingHistorySnapshot.exists) tx.set(existingHistoryRef, {...existingHistorySnapshot.data(), ...record}, {merge: true});
    else tx.set(existingHistoryRef, record, {merge: true});
    if (subscriptionId !== input.id) {
      tx.create(operation, {...operationData, id: input.id, sourceOperationId: subscriptionId, fingerprint: digest});
      tx.set(history, {...record, id: input.id, sourceOperationId: subscriptionId}, {merge: true});
    }
    return {
      ok: true, account: visible({...account, ...updates}, uid), status: 'APPROVED',
      subscriptionId, premiumActivated: true, automatic: true, charged: charged ? cost : 0,
      replay: subscriptionId !== input.id
    };
  });
}

function publicSponsorNotice(id, data) {
  const allowed = ['title', 'content', 'videoUrl', 'videoUrlEs', 'videoUrlPt', 'expandedImageUrl', 'expandedImageUrlEs', 'expandedImageUrlPt', 'externalUrl', 'titleColor', 'contentColor',
    'budget', 'budgetUnit', 'durationValue', 'durationUnit', 'isApproved', 'isEnabled', 'approvedAtMillis', 'expiresAtMillis', 'languageScope', 'chargedEssence'];
  return Object.fromEntries(allowed.filter(key => data[key] !== undefined).map(key => [key, data[key]]).concat([['id', id], ['tag', 'PUBLICIDAD']]));
}
/**
 * Settles a Premium request exactly once. Creating the request only validates
 * the balance; this transaction is the only path that may charge the essence
 * and activate Premium. Legacy requests created before this contract charged
 * at submission and are still reconciled without a second charge.
 */
export async function resolvePremiumSubscription(
  db,
  subscriptionId,
  approved,
  now = Date.now(),
  resolutionOperationId = `premium_resolution_${subscriptionId}`,
  {allowMissing = false, reason = '', automatic = false} = {}
) {
  ensure(typeof subscriptionId === 'string' && /^[a-zA-Z0-9_-]{8,80}$/.test(subscriptionId), 'invalid-argument', 'Solicitud de suscripción no válida');
  ensure(typeof approved === 'boolean', 'invalid-argument', 'Decisión de suscripción no válida');
  integer(now);
  const pendingRef = db.doc(`pending_premium_subscriptions/${subscriptionId}`);
  return db.runTransaction(async tx => {
    const pendingSnapshot = await tx.get(pendingRef);
    if (!pendingSnapshot.exists) {
      if (allowMissing) return {ok: true, skipped: true, subscriptionId};
      ensure(false, 'not-found', 'Solicitud de suscripción no disponible');
    }
    const pending = pendingSnapshot.data() ?? {};
    const status = String(pending.status ?? 'PENDING').toUpperCase();
    const requestedOutcome = approved ? 'APPROVED' : 'REJECTED';
    ensure(/^[a-zA-Z0-9_-]{1,128}$/.test(pending.userId ?? ''), 'not-found', 'Usuario no disponible');
    const uid = pending.userId;
    const profile = db.doc(`users/${uid}`);
    if (status === 'APPROVED' || status === 'REJECTED') {
      ensure(status === requestedOutcome, 'failed-precondition', 'La solicitud ya fue resuelta');
      const account = (await tx.get(profile)).data();
      ensure(account, 'not-found', 'Usuario no disponible');
      return {ok: true, account: visible(account, uid), subscriptionId, status, replay: true};
    }
    ensure(['PENDING', 'PROCESSING', 'REVIEW'].includes(status), 'failed-precondition', 'La solicitud ya no está pendiente');
    const supportReportId = pending.supportReportId ?? `subscription_${subscriptionId}`;
    const supportRef = db.doc(`support_reports/${supportReportId}`);
    const pendingMessageRef = profile.collection('messages').doc(`subscription_pending_${subscriptionId}`);
    const resultMessageRef = profile.collection('messages').doc(`subscription_result_${subscriptionId}`);
    const operationRef = profile.collection('economy_operations').doc(subscriptionId);
    const historyRef = profile.collection('subscription_history').doc(subscriptionId);
    const refundId = `premium_refund_${subscriptionId}`;
    const refundOperationRef = profile.collection('economy_operations').doc(refundId);
    // This server-owned lock is the canonical account-wide guard. The profile
    // field is retained for compatibility with older clients, but it cannot
    // be the only protection when an old request missed that field.
    const premiumLockRef = db.doc(`premium_subscription_locks/${uid}`);
    const accountSnapshot = await tx.get(profile);
    const deletionSnapshot = await tx.get(db.doc(`account_deletions/${uid}`));
    const operationSnapshot = await tx.get(operationRef);
    const historySnapshot = await tx.get(historyRef);
    const refundSnapshot = await tx.get(refundOperationRef);
    const supportSnapshot = await tx.get(supportRef);
    const pendingMessageSnapshot = await tx.get(pendingMessageRef);
    const premiumLockSnapshot = await tx.get(premiumLockRef);
    const account = accountSnapshot.data();
    ensure(account, 'not-found', 'Usuario no disponible');
    ensure(!['PROCESSING', 'DATA_PURGED', 'COMPLETED'].includes(deletionSnapshot.data()?.status), 'failed-precondition', 'La cuenta no está disponible');
    const activePendingId = account.pendingPremiumSubscriptionId;
    ensure(!activePendingId || activePendingId === subscriptionId, 'failed-precondition', 'La cuenta tiene otra solicitud de suscripción pendiente');
    const premiumLock = premiumLockSnapshot.data() ?? {};
    const lockedSubscriptionId = typeof premiumLock.subscriptionId === 'string' ? premiumLock.subscriptionId : '';
    const lockedStatus = String(premiumLock.status ?? '').toUpperCase();
    ensure(!isPremiumPendingStatus(lockedStatus) || !lockedSubscriptionId || lockedSubscriptionId === subscriptionId,
      'failed-precondition', 'La cuenta tiene otra solicitud de suscripción pendiente');
    if (approved) ensure(!account.banned && !['banned'].includes(account.role) && !['banned'].includes(account.secondaryRole), 'permission-denied', 'La cuenta está suspendida');
    const currency = String(pending.currency ?? '').toUpperCase();
    ensure(['BLUE', 'ORANGE'].includes(currency), 'failed-precondition', 'La moneda de la solicitud no es válida');
    const cost = integer(pending.cost, 1);
    const days = integer(pending.days, 1, 3650);
    const label = String(pending.label ?? 'Premium');
    const abbreviation = currency === 'BLUE' ? 'EA' : 'EN';
    const language = pending.language === 'pt' ? 'pt' : 'es';
    const approvalDebit = pending.chargeOnApproval === true || pending.billingMode === 'APPROVE_DEBIT';
    const essenceWasDebited = pending.essenceDebited === true || !approvalDebit;
    let decisionApproved = approved;
    let resolutionReason = String(reason ?? '').trim().slice(0, 1000);
    const available = balance(account, currency);
    // A user can spend the balance while the administrator is reviewing the
    // request. Resolve that race as a rejection instead of leaving the ticket
    // pending or allowing a negative balance.
    if (decisionApproved && approvalDebit && !essenceWasDebited && available < cost) {
      decisionApproved = false;
      resolutionReason = resolutionReason || (language === 'pt'
        ? 'Saldo insuficiente no momento da aprovação.'
        : 'Saldo insuficiente al momento de la aprobación.');
    }
    const shouldCharge = decisionApproved && approvalDebit && !essenceWasDebited;
    const shouldRefund = !decisionApproved && essenceWasDebited;
    const finalStatus = decisionApproved ? 'APPROVED' : 'REJECTED';
    const premiumUntil = decisionApproved ? integer(Math.max(deadline(account.premiumUntil), now) + days * DAY) : deadline(account.premiumUntil);
    const text = decisionApproved
      ? (language === 'pt'
        ? `Sua assinatura Premium (${label}) foi ativada${automatic ? ' automaticamente' : ''}. Foram descontadas ${cost} ${abbreviation}. O Premium está ativo até ${new Date(premiumUntil).toISOString()}.`
        : `Tu suscripción Premium (${label}) se activó${automatic ? ' automáticamente' : ''}. Se descontaron ${cost} ${abbreviation}. Premium está activo hasta ${new Date(premiumUntil).toISOString()}.`)
      : (language === 'pt'
        ? `Sua solicitação de Premium (${label}) foi rejeitada. ${shouldRefund ? `${cost} ${abbreviation} foram devolvidas ao seu saldo` : 'Nenhuma essência foi descontada'}${resolutionReason ? `: ${resolutionReason}` : '.'}`
        : `Tu solicitud de Premium (${label}) fue rechazada. ${shouldRefund ? `Se devolvieron ${cost} ${abbreviation} a tu saldo` : 'No se descontaron esencias'}${resolutionReason ? `: ${resolutionReason}` : '.'}`);
    const updates = {
      ...(decisionApproved ? {premiumUntil, subscriptionPlan: `Suscripción Premium ${label}`} : {}),
      ...(shouldCharge ? {[currency === 'BLUE' ? 'blueEssence' : 'orangeEssence']: integer(available - cost)} : {}),
      ...(shouldRefund ? {[currency === 'BLUE' ? 'blueEssence' : 'orangeEssence']: integer(available + cost)} : {}),
      ...(activePendingId === subscriptionId ? {pendingPremiumSubscriptionId: FieldValue.delete()} : {}),
      lastEconomyOperation: resolutionOperationId
    };
    const settledReceipt = receipt(subscriptionId, now,
      decisionApproved ? 'ESSENCE_PURCHASE_APPROVED' : shouldRefund ? 'PREMIUM_REFUND' : 'PREMIUM_REQUEST_REJECTED',
      decisionApproved ? `Suscripción Premium ${label}` : 'Solicitud de suscripción Premium rechazada',
      decisionApproved ? `-${cost} ${abbreviation}` : shouldRefund ? `+${cost} ${abbreviation}` : 'Sin cargo',
      decisionApproved ? 'Completado' : shouldRefund ? 'Rechazado y reembolsado' : 'Rechazado sin cargo', decisionApproved ? days : 0);
    const priorHistory = historySnapshot.data() ?? {};
    const priorOperation = operationSnapshot.data() ?? {};
    const support = supportSnapshot.data();
    const pendingMessage = pendingMessageSnapshot.data() ?? {};
    const resultMessage = {
      id: `subscription_result_${subscriptionId}`,
      title: decisionApproved
        ? (language === 'pt' ? 'Assinatura Premium aprovada' : 'Suscripción Premium aprobada')
        : (language === 'pt' ? 'Assinatura Premium rejeitada' : 'Suscripción Premium rechazada'),
      content: text,
      // The internal SUSCRIPCION label belongs only to the administrator's
      // request. The user receives a normal inbox result message.
      tag: 'GENERAL', panel: 'INBOX', timestamp: now, timestampMillis: now,
      createdAt: serverTime(), isRead: false, status: finalStatus,
      subscriptionId, historyRecord: settledReceipt
    };
    if (shouldRefund) ensure(!refundSnapshot.exists, 'already-exists', 'El reembolso ya fue aplicado');
    tx.update(profile, updates);
    tx.set(pendingRef, {
      ...pending, status: finalStatus, isApproved: decisionApproved, resolvedAtMillis: now,
      resolvedAt: serverTime(), resolutionOperationId, premiumUntil: decisionApproved ? premiumUntil : 0,
      essenceDebited: essenceWasDebited || shouldCharge,
      chargedAtMillis: shouldCharge ? now : (pending.chargedAtMillis ?? 0),
      refundedAtMillis: shouldRefund ? now : (pending.refundedAtMillis ?? 0), automatic,
      resolutionReason
    }, {merge: true});
    tx.set(premiumLockRef, {
      userId: uid, subscriptionId, status: finalStatus, plan: pending.plan ?? '',
      currency, cost, days, chargeOnApproval: approvalDebit,
      essenceDebited: essenceWasDebited || shouldCharge,
      resolvedAtMillis: now, updatedAtMillis: now, updatedAt: serverTime()
    }, {merge: true});
    tx.set(operationRef, {
      ...priorOperation, id: subscriptionId, userId: uid, status: finalStatus,
      settledAtMillis: now, resolutionOperationId, receipt: settledReceipt,
      ...(decisionApproved ? {premiumUntil, charged: shouldCharge ? cost : 0, chargedAtMillis: shouldCharge ? now : (priorOperation.chargedAtMillis ?? 0)} :
        {refunded: shouldRefund ? cost : 0, ...(shouldRefund ? {refundOperationId: refundId} : {})})
    }, {merge: true});
    tx.set(historyRef, {...priorHistory, ...settledReceipt}, {merge: true});
    if (shouldRefund) {
      const refundRecord = receipt(refundId, now, 'PREMIUM_REFUND', 'Suscripción Premium rechazada y reembolsada', `+${cost} ${abbreviation}`);
      tx.create(refundOperationRef, {id: refundId, userId: uid, actorUid: 'service', kind: 'PREMIUM_REFUND', cost, currency, receipt: refundRecord, createdAt: serverTime(), timestamp: now});
      tx.set(profile.collection('subscription_history').doc(refundId), refundRecord);
    }
    if (pendingMessageSnapshot.exists) tx.set(pendingMessageRef, {...pendingMessage, status: finalStatus, resolvedAtMillis: now, content: text}, {merge: true});
    tx.set(resultMessageRef, resultMessage, {merge: true});
    if (support) tx.set(supportRef, {
      status: finalStatus === 'APPROVED' ? (automatic ? 'AUTO_APPROVED' : 'ACCEPTED') : 'REJECTED', isCompleted: true, staffRead: true, userCanReply: false,
      updatedAt: serverTime(), lastMessageAt: serverTime(), premiumDecision: finalStatus,
      premiumDecisionAtMillis: now, premiumUntil: decisionApproved ? premiumUntil : 0,
      adminReply: text, lastAdminReply: text, repliedBy: automatic ? 'Sistema Coach' : 'Administrador', repliedAt: serverTime()
    }, {merge: true});
    return {ok: true, account: visible({...account, ...updates}, uid), subscriptionId, status: finalStatus,
      refunded: shouldRefund ? cost : 0, charged: shouldCharge ? cost : 0,
      autoRejected: approved && !decisionApproved};
  });
}

export async function executeEconomy(db, auth, raw, clock = Date.now, {requestedAtMillis, identities, sourceRequestId} = {}) {
  ensure(auth && auth.uid && auth.token?.firebase?.sign_in_provider !== 'anonymous' && auth.token?.email !== 'coach.guest.reader@gmail.com', 'unauthenticated', 'Inicia sesión');
  const input = {...validateInput(raw)}, admin = auth.token?.admin === true;
  const queuedSourceRequestId = input.queuedRequestId;
  ensure(!adminActions.has(input.action) || admin, 'permission-denied', 'No tienes permisos para esta operación');
  // Retired in every client, including older installed versions. Existing settlements remain recoverable.
  ensure(input.action !== 'REDEEM', 'failed-precondition', 'Esta operación ya no está disponible');
  if (input.action === 'SPONSOR_RESOLVE' && input.queuedRequestId) {
    ensure(typeof input.approved === 'boolean' && typeof input.sponsorId === 'string' && /^[a-zA-Z0-9_-]{8,80}$/.test(input.sponsorId),
      'invalid-argument', 'Solicitud no válida');
    ensure(typeof input.queuedRequestId === 'string' && /^[a-zA-Z0-9_~-]{8,210}$/.test(input.queuedRequestId), 'invalid-argument', 'Solicitud no válida');
    const operatorAccount = await db.doc(`users/${auth.uid}`).get();
    const operatorDeletion = await db.doc(`account_deletions/${auth.uid}`).get();
    allowedAccount(operatorAccount.data(), operatorDeletion.data());
    const queued = (await db.doc(`economy_requests/${input.queuedRequestId}`).get()).data();
    ensure(queued?.payload?.action === 'SPONSOR' && queued.operationId === input.sponsorId && queued.payload.id === input.sponsorId,
      'invalid-argument', 'Solicitud no válida');
    if (input.approved === false) {
      const cancelled = await db.runTransaction(async tx => {
        const request = db.doc(`economy_requests/${input.queuedRequestId}`);
        const fresh = await tx.get(request);
        const ad = await tx.get(db.doc(`pending_sponsor_ads/${input.sponsorId}`));
        const charge = await tx.get(db.doc(`users/${queued.userId}/economy_operations/${input.sponsorId}`));
        if (ad.exists || charge.exists) return false;
        ensure(fresh.get('operationId') === input.sponsorId, 'failed-precondition', 'La solicitud cambió');
        const outcome = {operationId: input.sponsorId, status: 'FAILED', result: null,
          error: {code: 'cancelled', message: 'Solicitud rechazada sin cargo'}, completedAt: serverTime()};
        tx.update(request, {...outcome, lease: FieldValue.delete(), leaseUntil: FieldValue.delete()});
        tx.set(db.doc(`economy_results/${queued.userId}~${input.sponsorId}`), {...outcome, userId: queued.userId});
        return true;
      });
      if (cancelled) return {ok: true, refunded: 0};
    }
    if (!(await db.doc(`pending_sponsor_ads/${input.sponsorId}`).get()).exists) {
      ensure(['PENDING', 'PROCESSING', 'REVIEW'].includes(queued.status), 'failed-precondition', 'La solicitud ya fue resuelta');
      const owner = await (identities ?? getAuth()).getUser(queued.userId);
      ensure(!owner.disabled && owner.providerData.some(p => p.providerId !== 'anonymous'), 'unauthenticated', 'La cuenta no está disponible');
      ensure(Number.isInteger(queued.authTime) && queued.authTime * 1000 >= (Date.parse(owner.tokensValidAfterTime ?? '') || 0), 'unauthenticated', 'Inicia sesión');
      // Use the original operation ID: a simultaneous worker or retry cannot charge twice.
      await executeEconomy(db, {uid: owner.uid, token: {...owner.customClaims, email: owner.email ?? '', firebase: {sign_in_provider: 'password'}}},
        queued.payload, clock, {requestedAtMillis: queued.createdAt?.toMillis?.() ?? 0, sourceRequestId: input.queuedRequestId});
    }
    delete input.queuedRequestId;
  }
  const now = integer(clock()), digest = fingerprint(input);
  if (input.action === 'PREMIUM_RESOLVE') {
    return resolvePremiumSubscription(db, input.subscriptionId, input.approved, now, input.id, {reason: input.reason ?? ''});
  }
  if (input.action === 'PURCHASE') {
    return executePremiumPurchase(db, auth, input, now, digest);
  }
  const operator = db.doc(`users/${auth.uid}`);
  if (input.action === 'CLEANUP') {
    const active = await operator.get(), deletion = await db.doc(`account_deletions/${auth.uid}`).get();
    allowedAccount(active.data(), deletion.data());
    const old = await db.collection('cash_redemptions').where('status', 'in', ['PAID', 'REJECTED']).limit(400).get();
    const expired = old.docs.filter(d => (d.get('historyDeleteAtMillis') ?? ((d.get('resolvedAtMillis') || now) + 14 * DAY)) <= now);
    const batch = db.batch(); for (const doc of expired) batch.delete(doc.ref); if (expired.length) await batch.commit();
    return {ok: true, count: expired.length};
  }
  if (input.action === 'PURCHASE_ESSENCE') return executeEssencePurchase(db, auth, input, now, digest);
  return db.runTransaction(async tx => {
    const operatorDoc = await tx.get(operator), operatorDeletion = await tx.get(db.doc(`account_deletions/${auth.uid}`));
    allowedAccount(operatorDoc.data(), operatorDeletion.data());
    let uid = input.uid ?? auth.uid, redemption, requestRef, sponsorRequest;
    if (input.action === 'RESOLVE') {
      ensure(typeof input.redemptionId === 'string' && /^[a-zA-Z0-9_-]{8,80}$/.test(input.redemptionId) && typeof input.paid === 'boolean', 'invalid-argument', 'Solicitud no válida');
      requestRef = db.doc(`cash_redemptions/${input.redemptionId}`); redemption = (await tx.get(requestRef)).data();
      ensure(redemption && /^[a-zA-Z0-9_-]{1,128}$/.test(redemption.userId), 'not-found', 'Solicitud no disponible'); uid = redemption.userId;
    }
    if (input.action === 'SPONSOR_RESOLVE') {
      ensure(typeof input.sponsorId === 'string' && /^[a-zA-Z0-9_-]{8,80}$/.test(input.sponsorId) && typeof input.approved === 'boolean', 'invalid-argument', 'Solicitud no válida');
      requestRef = db.doc(`pending_sponsor_ads/${input.sponsorId}`);
      sponsorRequest = (await tx.get(requestRef)).data();
      ensure(sponsorRequest && /^[a-zA-Z0-9_-]{1,128}$/.test(sponsorRequest.userId ?? ''), 'not-found', 'Solicitud no disponible');
      uid = sponsorRequest.userId;
    }
    const profile = db.doc(`users/${uid}`), accountDoc = uid === auth.uid ? operatorDoc : await tx.get(profile);
    const account = accountDoc.data(); ensure(account, 'not-found', 'Usuario no disponible');
    const deletion = uid === auth.uid ? operatorDeletion : await tx.get(db.doc(`account_deletions/${uid}`));
    // Settlement/refund of an existing request remains possible during recovery,
    // but a completed purge must never recreate an account or its personal data.
    if (input.action !== 'RESOLVE' && input.action !== 'ROLE') allowedAccount(account, deletion.data());
    else ensure(!['PROCESSING', 'DATA_PURGED', 'COMPLETED'].includes(deletion.data()?.status), 'failed-precondition', 'La cuenta no está disponible');
    const operation = profile.collection('economy_operations').doc(input.id), previous = await tx.get(operation);
    if (previous.exists) {
      ensure(previous.get('fingerprint') === digest && previous.get('actorUid') === auth.uid, 'already-exists', 'El identificador ya pertenece a otra operación');
      return {ok: true, account: visible(account, uid)};
    }
    const updates = {}, writes = []; let record, metadata = {};
    if (input.action === 'SPONSOR_RESOLVE') {
      const current = sponsorRequest;
      const settled = current.isApproved === true || current.status === 'REFUNDED' || Number(current.refundedAtMillis ?? 0) > 0;
      if (settled) {
        ensure(input.approved === current.isApproved, 'failed-precondition', 'La solicitud ya fue resuelta');
        const registry = await tx.get(db.doc('system_config/app_notices'));
        const notices = (registry.get('notices') ?? []).filter(n => n && n.id !== input.sponsorId);
        if (input.approved) {
          const published = publicSponsorNotice(input.sponsorId, current);
          tx.set(db.doc('system_config/app_notices'), {notices: [...notices, published]}, {merge: true});
          tx.set(db.doc(`app_notices/${input.sponsorId}`), published);
        for (const key of ['videoUrl','videoUrlEs','videoUrlPt','expandedImageUrl','expandedImageUrlEs','expandedImageUrlPt']) {
          const match = /^gs:\/\/wild-rift-drafting\.firebasestorage\.app\/notice_videos\/([^/]+)\/([a-zA-Z0-9_-]+\.mp4)$/.exec(current[key] ?? '');
          if (match && match[1] === uid) tx.set(db.doc(`published_media/${match[2]}`), {ownerUid: uid, noticeId: input.sponsorId});
        }
        } else {
          tx.set(db.doc('system_config/app_notices'), {notices}, {merge: true});
          tx.delete(db.doc(`app_notices/${input.sponsorId}`));
        }
        return {ok: true, account: visible(account, uid)};
      }
      const registry = await tx.get(db.doc('system_config/app_notices'));
      const notices = (registry.get('notices') ?? []).filter(n => n && n.id !== input.sponsorId);
      // A direct moderation call can resolve an ad that was first submitted
      // through the durable queue. Close that original row in this transaction
      // so the sponsor does not keep seeing a stale request. Do not run a
      // collection query inside the transaction: on production it may require
      // an index and leaves the decision in the fallback queue for minutes.
      // Queue documents use one of these deterministic IDs (the first one is
      // supplied by the worker when it is reconciling an explicit request).
      const sourceIds = [...new Set([sourceRequestId, queuedSourceRequestId, `${uid}~${input.sponsorId}`, uid].filter(Boolean))];
      const sourceRows = [];
      for (const sourceId of sourceIds) {
        const source = await tx.get(db.doc(`economy_requests/${sourceId}`));
        if (source.exists) sourceRows.push(source);
      }
      // Firestore requires every read before the first write, including queue reconciliation.
      const chargeSnapshot = !input.approved
        ? await tx.get(profile.collection('economy_operations').doc(input.sponsorId)) : null;
      const refundId = `sponsor_refund_${input.sponsorId}`;
      const refundOperation = profile.collection('economy_operations').doc(refundId);
      const refundSnapshot = !input.approved ? await tx.get(refundOperation) : null;
      const sourceOutcome = {operationId: input.sponsorId, status: 'COMPLETED',
        result: {ok: true, resolvedByModeration: true, approved: input.approved},
        completedAt: serverTime()};
      for (const source of sourceRows) {
        const sourceData = source.data();
        if (sourceData.userId && sourceData.payload?.action === 'SPONSOR' &&
            ['PENDING', 'PROCESSING', 'REVIEW'].includes(sourceData.status)) {
          tx.update(source.ref, {...sourceOutcome, lease: FieldValue.delete(), leaseUntil: FieldValue.delete()});
          tx.set(db.doc(`economy_results/${sourceData.userId}~${input.sponsorId}`),
            {...sourceOutcome, userId: sourceData.userId});
        }
      }
      if (input.approved) {
        const unit = (current.durationUnit ?? 'day').toString().toLowerCase();
        const unitMillis = {hour: 60 * 60 * 1000, day: DAY, week: 7 * DAY, month: 30 * DAY}[unit] ?? DAY;
        const maximum = {hour: 12, day: 3, week: 2, month: 6}[unit] ?? 3;
        const changes = {isApproved: true, isEnabled: true, status: 'APROBADA', approvedAtMillis: now,
          expiresAtMillis: now + unitMillis * integer(current.durationValue, 1, maximum)};
        const published = publicSponsorNotice(input.sponsorId, {...current, ...changes});
        tx.update(requestRef, changes);
        tx.set(db.doc('system_config/app_notices'), {notices: [...notices, published]}, {merge: true});
        tx.set(db.doc(`app_notices/${input.sponsorId}`), published);
        for (const key of ['videoUrl','videoUrlEs','videoUrlPt','expandedImageUrl','expandedImageUrlEs','expandedImageUrlPt']) {
          const match = /^gs:\/\/wild-rift-drafting\.firebasestorage\.app\/notice_videos\/([^/]+)\/([a-zA-Z0-9_-]+\.mp4)$/.exec(current[key] ?? '');
          if (match && match[1] === uid) tx.set(db.doc(`published_media/${match[2]}`), {ownerUid: uid, noticeId: input.sponsorId});
        }
        record = receipt(input.id, now, 'SPONSOR_APPROVAL', 'Anuncio patrocinado aprobado', '0 EA');
        metadata = {kind: 'SPONSOR_RESOLUTION', sponsorId: input.sponsorId, approved: true, refunded: 0};
      } else {
        const refund = integer(current.chargedEssence, 1);
        const charge = chargeSnapshot.data();
        ensure(charge?.kind === 'SPONSOR' && integer(charge.cost) === refund, 'failed-precondition', 'No se pudo verificar el cargo del anuncio');
        ensure(!refundSnapshot.exists, 'already-exists', 'El reembolso ya fue aplicado');
        const refundRecord = receipt(refundId, now, 'SPONSOR_REFUND', 'Anuncio patrocinado rechazado y reembolsado', `+${refund} EA`);
        updates.blueEssence = integer(balance(account, 'BLUE') + refund);
        tx.create(refundOperation, {id: refundId, userId: uid, actorUid: auth.uid, kind: 'SPONSOR_REFUND', cost: refund, receipt: refundRecord, createdAt: serverTime(), timestamp: now});
        tx.set(profile.collection('subscription_history').doc(refundId), refundRecord);
        tx.update(requestRef, {status: 'REJECTED', isApproved: false, isEnabled: false, refundedAtMillis: now});
        tx.set(db.doc('system_config/app_notices'), {notices}, {merge: true});
        tx.delete(db.doc(`app_notices/${input.sponsorId}`));
        record = receipt(input.id, now, 'SPONSOR_REJECTION', 'Anuncio patrocinado rechazado y reembolsado', `+${refund} EA`);
        metadata = {kind: 'SPONSOR_RESOLUTION', sponsorId: input.sponsorId, approved: false, refunded: refund};
      }
    } else if (input.action === 'REDEEM') {
      const request = db.doc(`cash_redemptions/${input.id}`), existing = await tx.get(request);
      ensure(!existing.exists, 'already-exists', 'El identificador ya pertenece a otra solicitud');
      const config = await tx.get(db.doc('app_config/binance_fees'));
      const result = cashRedemption(account, input, admin, config.data());
      updates.orangeEssence = result.remaining;
      record = receipt(input.id, now, 'CASH_REDEMPTION', 'Canje de Esencia Naranja', `-${result.totalCost} EN`, 'Pendiente');
      metadata = {kind: 'CASH', currency: 'ORANGE', cost: input.amount, usd: input.amount, network: result.network, wallet: result.wallet, binanceEmail: result.binanceEmail, fee: result.fee, totalCost: result.totalCost};
      writes.push([request, {id: input.id, userId: uid, email: auth.token.email ?? '', userName: account.name ?? '', amount: input.amount, usd: input.amount, paymentCurrency: 'USDT', network: result.network, wallet: result.wallet, binanceEmail: result.binanceEmail, fee: result.fee, totalDeducted: result.totalCost, status: 'PENDING', requestedAt: serverTime(), requestedAtMillis: now}]);
      const id = `payment_${input.id}`, text = `Solicitud de pago: ${input.amount} USDT. Total descontado: ${result.totalCost} EN. Plazo de revisión: 24 a 72 horas.`;
      const ticket = {id, reportId: id, redemptionId: input.id, userId: uid, userEmail: auth.token.email ?? '', userName: account.name ?? 'Usuario', title: 'Solicitud de pago USDT', description: text, content: text, tag: 'PAGO', type: 'PAGO', panel: 'HISTORY', staffVisible: false, status: 'PENDING', staffRead: false, isRead: true, userRead: true, userCanReply: false, timestamp: now, createdAt: serverTime(), conversation: [
        {id: `${id}_initial`, senderName: account.name ?? 'Usuario', senderRole: 'USER', senderUid: uid, text, timestampMillis: now, isGreeting: false},
        {id: `${id}_system`, senderName: 'Sistema Coach', senderRole: 'SYSTEM', senderUid: '', text: 'Hola. El sistema ha recibido tu mensaje. El equipo de Coach te responderá aquí.', timestampMillis: now + 1, isGreeting: true}]};
      writes.push([db.doc(`support_reports/${id}`), ticket], [profile.collection('messages').doc(id), ticket]);
    } else if (input.action === 'RESOLVE') {
      const status = input.paid ? 'PAID' : 'REJECTED';
      if (redemption.status === status) return {ok: true, account: visible(account, uid)};
      ensure(redemption.status === 'PENDING', 'failed-precondition', 'La solicitud no se encuentra pendiente');
      const refund = integer(redemption.totalDeducted ?? redemption.amount + (redemption.fee ?? 0), 1);
      if (!input.paid) updates.orangeEssence = integer(balance(account, 'ORANGE') + refund);
      const ticketRef = db.doc(`support_reports/payment_${input.redemptionId}`), ticket = (await tx.get(ticketRef)).data() ?? {};
      const historyRef = profile.collection('subscription_history').doc(input.redemptionId), history = (await tx.get(historyRef)).data() ?? {};
      const text = input.paid ? `Tu solicitud de pago de ${redemption.amount} USDT ha sido procesada y pagada con éxito.` : `Tu solicitud de pago de ${redemption.amount} USDT ha sido rechazada y las esencias han sido reembolsadas.`;
      const id = `payment_${input.redemptionId}`, conversation = [...(ticket.conversation ?? []), {id: `${input.id}_reply`, senderName: 'Administrador', senderRole: 'SUPPORT', senderUid: auth.uid, text, timestampMillis: now, isGreeting: false}];
      const updated = {...ticket, id, reportId: id, userId: uid, title: 'Solicitud de pago USDT', tag: 'PAGO', type: 'PAGO', panel: 'HISTORY', staffVisible: false, status: input.paid ? 'RESUELTO' : 'RECHAZADO', isCompleted: true, conversation, adminReply: text, lastAdminReply: text, repliedBy: 'Administrador', repliedAt: serverTime(), lastMessageAt: serverTime(), isRead: false, userRead: false, hasNewAdminReply: true, hasNewReply: true, staffRead: true};
      writes.push([requestRef, {...redemption, status, resolvedAt: serverTime(), resolvedAtMillis: now, historyDeleteAtMillis: now + 14 * DAY}], [historyRef, {...history, status: input.paid ? 'Completado' : 'Rechazado y reembolsado'}], [ticketRef, updated], [profile.collection('messages').doc(id), {...updated, content: text, timestamp: now}]);
      record = receipt(input.id, now, 'CASH_RESOLUTION', 'Resolución de canje', input.paid ? '0 EN' : `+${refund} EN`);
      metadata = {kind: 'RESOLUTION', redemptionId: input.redemptionId, status, refunded: input.paid ? 0 : refund};
    } else if (input.action === 'ADJUST') {
      const amount = integer(input.amount, 1), old = balance(account, input.currency);
      ensure(typeof input.addition === 'boolean' && typeof input.notify === 'boolean', 'invalid-argument', 'Operación no válida');
      const change = input.addition ? amount : -Math.min(old, amount), field = input.currency === 'BLUE' ? 'blueEssence' : 'orangeEssence', abbreviation = input.currency === 'BLUE' ? 'EA' : 'EN';
      updates[field] = integer(old + change);
      record = receipt(input.id, now, 'ADMIN_ESSENCE_ADJUSTMENT', input.addition ? 'Regalo de Esencias' : 'Ajuste de Esencias', `${change > 0 ? '+' : ''}${change} ${abbreviation}`, input.addition ? 'Añadido por Administrador' : 'Descontado por Administrador');
      metadata = {kind: 'ADJUSTMENT', currency: input.currency, delta: change};
      if (input.notify) {
        ensure(typeof input.title === 'string' && input.title.length <= 200 && typeof input.customBody === 'string' && input.customBody.length <= 10000, 'invalid-argument', 'Mensaje no válido');
        const message = {id: input.id, title: input.title, content: input.customBody || `Se ha realizado un ajuste de ${record.amount} en tu saldo.`, tag: 'GENERAL', panel: 'INBOX', timestamp: now, timestampMillis: now, createdAt: serverTime(), isRead: false, historyRecord: record};
        writes.push([profile.collection('messages').doc(input.id), message]); updates.hasUnreadMessages = true; updates.unreadMessagesCount = FieldValue.increment(1);
      }
    } else if (input.action === 'PREMIUM_GRANT' || input.action === 'PREMIUM_REMOVE') {
      ensure(requestedAtMillis === undefined || deadline(account.lastPremiumChangedAt) <= requestedAtMillis,
        'failed-precondition', 'Premium ya fue actualizado por una operación más reciente');
      updates.lastPremiumChangedAt = now;
      ensure(!['admin', 'administrador'].includes(account.role), 'failed-precondition', 'El acceso de administración es vitalicio.');
      const days = input.action === 'PREMIUM_GRANT' ? integer(input.days, 1, 3650) : 0;
      ensure(input.action !== 'PREMIUM_GRANT' || typeof input.extend === 'boolean', 'invalid-argument', 'Operación no válida');
      updates.premiumUntil = days ? integer(Math.max(input.extend ? deadline(account.premiumUntil) : 0, now) + days * DAY) : 0;
      updates.subscriptionPlan = days ? 'ADMIN_GIFT' : 'FREE'; updates.lastModifiedByAdmin = now;
      if (!days && ['premium', 'moderador'].includes(account.role)) {
        updates.role = 'free';
        updates.last_role_update = now;
        updates.banned = false;
        updates.bannedTimestamp = 0;
      }
      if (!days && account.secondaryRole === 'moderador') updates.secondaryRole = '';
      record = receipt(input.id, now, days ? 'ADMIN_GIFT' : 'ADMIN_REVOCATION', days ? 'Suscripción Premium regalada' : 'Suscripción Premium retirada', days ? 'Regalo' : '0', 'Completado', days);
    } else if (input.action === 'ROLE') {
      ensure(requestedAtMillis === undefined || deadline(account.last_role_update) <= requestedAtMillis,
        'failed-precondition', 'El rol ya fue actualizado por una operación más reciente');
      ensure(['free', 'premium', 'banned', 'moderador', 'streamer', 'patrocinador', 'creador', 'creador_lvl2', 'creador_lvl3', 'creador_lvl4', 'creador_lvl5'].includes(input.role), 'invalid-argument', 'Rol no válido');
      Object.assign(updates, {role: input.role, banned: input.role === 'banned', last_role_update: now, bannedTimestamp: input.role === 'banned' ? now : 0});
      if (input.role === 'banned') updates.sessionToken = '';
      if (input.role === 'free') { updates.premiumUntil = 0; updates.subscriptionPlan = 'FREE'; }
      if (input.role === 'premium' && deadline(account.premiumUntil) <= now) updates.premiumUntil = now + 30 * DAY;
      record = receipt(input.id, now, 'ADMIN_ROLE_CHANGE', 'Rol actualizado', '0');
    } else if (input.action === 'SUBSCRIBE' || input.action === 'UNSUBSCRIBE') {
      ensure(typeof input.creatorUid === 'string' && /^[a-zA-Z0-9_-]{1,128}$/.test(input.creatorUid) && input.creatorUid !== uid, 'invalid-argument', 'Creador no válido');
      const subscriptions = Array.isArray(account.subscribedCreators) ? account.subscribedCreators : [];
      const subscribed = subscriptions.includes(input.creatorUid);
      if (subscribed === (input.action === 'SUBSCRIBE')) return {ok: true, account: visible(account, uid)};
      const creatorRef = db.doc(`users/${input.creatorUid}`), creator = (await tx.get(creatorRef)).data();
      const creatorDeletion = (await tx.get(db.doc(`account_deletions/${input.creatorUid}`))).data();
      const entry = creatorRef.collection('creator_subscribers').doc(uid), membership = (await tx.get(entry)).data();
      if (input.action === 'SUBSCRIBE') {
        allowedAccount(creator, creatorDeletion);
        const levels = {creador: [50, 50], creador_lvl2: [150, 60], creador_lvl3: [250, 70], creador_lvl4: [350, 80], creador_lvl5: [500, 80], moderador: [99999, 80], streamer: [99999, 80], admin: [99999, 80]};
        const level = levels[creator.role] ?? levels[creator.secondaryRole]; ensure(level, 'failed-precondition', 'Creador no válido');
        const legacy = await tx.get(db.collection('users').where('subscribedCreators', 'array-contains', input.creatorUid));
        const count = integer(creator.creatorSubscriberCount ?? legacy.size);
        ensure(count < level[0], 'failed-precondition', 'El creador alcanzó su límite de suscriptores');
        const remaining = balance(account, 'ORANGE') - 5; ensure(remaining >= 0, 'failed-precondition', 'Esencias insuficientes');
        const rawReward = 5 * level[1] / 100, reward = rawReward === 2.5 ? 2 : Math.round(rawReward);
        updates.orangeEssence = remaining; updates.subscribedCreators = [...subscriptions, input.creatorUid];
        record = receipt(input.id, now, 'CREATOR_SUBSCRIPTION', 'Suscripción a Creador', '-5 EN');
        ensure(!(await tx.get(creatorRef.collection('economy_operations').doc(input.id))).exists && !(await tx.get(creatorRef.collection('subscription_history').doc(input.id))).exists, 'already-exists', 'El identificador ya pertenece a otra operación');
        const creatorReceipt = receipt(input.id, now, 'CREATOR_SUBSCRIPTION_REWARD', 'Pago por Suscriptor', `+${reward} EN`, 'Añadido por Suscripción');
        writes.push([entry, {userId: uid, operationId: input.id, active: true, subscribedAt: serverTime()}], [creatorRef.collection('subscription_history').doc(input.id), creatorReceipt], [creatorRef.collection('economy_operations').doc(input.id), {id: input.id, kind: 'CREATOR_REWARD', userId: input.creatorUid, actorUid: 'service', timestamp: now, createdAt: serverTime(), cost: 5, reward, receipt: creatorReceipt}], [creatorRef.collection('messages').doc(input.id), {id: input.id, title: '¡Nueva Suscripción con Esencia Naranja!', content: `Un usuario se ha suscrito a tu perfil. Se añadieron ${reward} EN.`, tag: 'GENERAL', panel: 'CREATOR', timestamp: now, timestampMillis: now, createdAt: serverTime(), isRead: false}]);
        tx.update(creatorRef, {orangeEssence: integer(balance(creator, 'ORANGE') + reward), creatorSubscriberCount: count + 1, hasUnreadMessages: true, unreadMessagesCount: FieldValue.increment(1)});
        metadata = {kind: 'CREATOR_SUBSCRIPTION', creatorUid: input.creatorUid, cost: 5, reward};
      } else {
        updates.subscribedCreators = subscriptions.filter(v => v !== input.creatorUid);
        if (creator && membership?.active) {
          tx.update(creatorRef, {creatorSubscriberCount: Math.max(0, integer(creator.creatorSubscriberCount ?? 1) - 1)});
          tx.delete(entry);
        }
        record = receipt(input.id, now, 'CREATOR_UNSUBSCRIBE', 'Suscripción a Creador retirada', '0 EN');
      }
    } else if (input.action === 'SPONSOR') {
      for (const key of ['videoUrl','videoUrlEs','videoUrlPt','expandedImageUrl','expandedImageUrlEs','expandedImageUrlPt']) {
        const value = input.notice[key] ?? '';
        if (value.startsWith('gs://')) ensure(value.startsWith(`gs://wild-rift-drafting.firebasestorage.app/notice_videos/${uid}/`),
          'permission-denied', 'El video debe pertenecer a tu cuenta');
      }
      // Rejection and an in-flight worker serialize on the same request document.
      for (const id of new Set([sourceRequestId, `${uid}~${input.id}`, uid].filter(Boolean))) {
        const queue = await tx.get(db.doc(`economy_requests/${id}`));
        ensure(!(queue.get('operationId') === input.id && queue.get('status') === 'FAILED'),
          'failed-precondition', 'La solicitud ya fue rechazada');
      }
      ensure(hasSponsorRole(account, admin), 'permission-denied', 'Tu cuenta no tiene el rol de patrocinador');
      const registry = await tx.get(db.doc('system_config/app_notices'));
      const active = (registry.get('notices') ?? []).filter(n => ['PUBLICIDAD', 'ADS'].includes((n.tag ?? '').toUpperCase()) && n.isApproved && n.isEnabled && (!n.expiresAtMillis || n.expiresAtMillis > now)).length;
      const price = sponsorPrice(input.notice, active);
      ensure(integer(input.expectedCost) === price.cost, 'failed-precondition', 'El costo ha cambiado. Revisa el total antes de confirmar.');
      const pendingRef = db.doc(`pending_sponsor_ads/${input.id}`);
      const existingPending = await tx.get(pendingRef);
      if (existingPending.exists && existingPending.get('manualAdminDecision') === true) {
        const approved = existingPending.get('isApproved') === true;
        record = receipt(input.id, now, approved ? 'SPONSOR_APPROVAL' : 'SPONSOR_REJECTION',
          approved ? 'Anuncio patrocinado aprobado' : 'Anuncio rechazado por administrador', '0 EA', 'Completado');
        metadata = {kind: 'SPONSOR', cost: 0, currency: 'BLUE', manualAdminDecision: true, approved};
      } else {
        ensure(!existingPending.exists, 'already-exists', 'El identificador ya pertenece a otro anuncio');
        const remaining = balance(account, 'BLUE') - price.cost; ensure(remaining >= 0, 'failed-precondition', 'Esencias insuficientes');
        updates.blueEssence = remaining;
        const n = input.notice;
        const languageScope = String(n.languageScope ?? 'ALL').trim().toUpperCase();
        const notice = {id: input.id, title: n.title, content: n.content, videoUrl: n.videoUrl, videoUrlEs: n.videoUrlEs ?? '', videoUrlPt: n.videoUrlPt ?? '', expandedImageUrl: n.expandedImageUrl, expandedImageUrlEs: n.expandedImageUrlEs ?? '', expandedImageUrlPt: n.expandedImageUrlPt ?? '', externalUrl: n.externalUrl, titleColor: /^#[a-fA-F0-9]{6}$/.test(n.titleColor ?? '') ? n.titleColor : '#FFD700', languageScope, tag: 'PUBLICIDAD', budget: price.budget, budgetUnit: n.durationUnit, durationValue: n.durationValue, durationUnit: n.durationUnit, isApproved: false, isEnabled: false, sponsorEmail: auth.token.email ?? '', userId: uid, chargedEssence: price.cost, createdAt: now};
        writes.push([pendingRef, notice]);
        record = receipt(input.id, now, 'SPONSOR_SUBMISSION', 'Anuncio enviado a revisión', `-${price.cost} EA`, 'Pendiente');
        metadata = {kind: 'SPONSOR', cost: price.cost, currency: 'BLUE'};
      }
    }
    updates.lastEconomyOperation = input.id;
    tx.update(profile, updates);
    tx.create(operation, {id: input.id, userId: uid, actorUid: auth.uid, action: input.action, fingerprint: digest, timestamp: now, createdAt: serverTime(), receipt: record, ...metadata});
    tx.create(profile.collection('subscription_history').doc(input.id), record);
    for (const [ref, data] of writes) tx.set(ref, data);
    return {ok: true, account: visible({...account, ...updates}, uid)};
  });
}
