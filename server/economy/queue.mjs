import {FieldValue} from 'firebase-admin/firestore';
import {randomUUID} from 'node:crypto';
import {executeEconomy} from './service.mjs';
import {ensure, EconomyError} from './policy.mjs';

export async function readQueueRows(requests, {startedAt, limit, manualReview}) {
  // Separate pending commands from expired leases so one broken command cannot block new users.
  let pending, recovery, review = {docs: []};
  try {
    [pending, recovery, review] = await Promise.all([
      requests.where('status', '==', 'PENDING').orderBy('createdAt').limit(limit).get(),
      requests.where('status', '==', 'PROCESSING').where('leaseUntil', '<=', startedAt).orderBy('leaseUntil').limit(limit).get(),
      manualReview ? requests.where('status', '==', 'REVIEW').orderBy('createdAt').limit(limit).get() : {docs: []}
    ]);
  } catch (error) {
    if (error.code !== 9 && error.code !== 'failed-precondition') throw error;
    // Keep the existing trusted worker available while a Firestore index is
    // building. The bounded fallback cannot exhaust runner memory.
    [pending, recovery, review] = await Promise.all([
      requests.where('status', '==', 'PENDING').limit(limit).get(),
      requests.where('status', '==', 'PROCESSING').limit(limit).get(),
      manualReview ? requests.where('status', '==', 'REVIEW').limit(limit).get() : {docs: []}
    ]);
  }
  const eligibleRecovery = recovery.docs.filter(row => (row.get('leaseUntil') ?? 0) <= startedAt);
  const rows = (manualReview ? review.docs : [...pending.docs, ...eligibleRecovery]).sort((a, b) =>
    (a.get('createdAt')?.toMillis?.() ?? 0) - (b.get('createdAt')?.toMillis?.() ?? 0)).slice(0, limit);
  return rows;
}

/** Process one durable command. Event-driven and scheduled workers share this path. */
export async function processQueueRow(db, auth, row, {clock = Date.now, leaseMillis = 120000, manualReview = false, expectedOperationId} = {}) {
  const lease = randomUUID(), now = clock();
  const command = await db.runTransaction(async tx => {
    const fresh = await tx.get(row.ref), data = fresh.data();
    if (!data || (expectedOperationId !== undefined && data.operationId !== expectedOperationId)
      || !['PENDING', 'PROCESSING', ...(manualReview ? ['REVIEW'] : [])].includes(data.status)
      || (data.status === 'PROCESSING' && data.leaseUntil > now)) return null;
    const attempts = (data.attempts ?? 0) + 1;
    tx.update(row.ref, {status: 'PROCESSING', lease, leaseUntil: now + leaseMillis, attempts});
    return {...data, attempts};
  });
  if (!command) return 'skipped';
  let result, failure;
  try {
    ensure(typeof command.userId === 'string' && command.payload?.id === command.operationId, 'invalid-argument', 'Solicitud no válida');
    const user = await auth.getUser(command.userId);
    ensure(!user.disabled && user.providerData?.some(provider => provider.providerId !== 'anonymous') && user.email !== 'coach.guest.reader@gmail.com', 'unauthenticated', 'Inicia sesión');
    const revokedAt = Date.parse(user.tokensValidAfterTime ?? '') || 0;
    ensure(Number.isInteger(command.authTime) && command.authTime * 1000 >= revokedAt, 'unauthenticated', 'Inicia sesión');
    // Read current signed claims from Auth, never privileges supplied in the command.
    result = await executeEconomy(db, {uid: command.userId, token: {...user.customClaims, email: user.email ?? '', firebase: {sign_in_provider: 'password'}}}, command.payload, clock, {requestedAtMillis: command.createdAt?.toMillis?.() ?? 0, identities: auth, sourceRequestId: row.id});
  } catch (error) {
    failure = error instanceof EconomyError ? {code: error.code, message: error.message}
      : error.code === 'auth/user-not-found' ? {code: 'unauthenticated', message: 'Inicia sesión'} : null;
    if (!failure) {
      // A commit may have succeeded even if its response was lost. Keep the same ID
      // and require human reconciliation after bounded retries; never start a new charge.
      const review = command.attempts >= 8;
      await db.runTransaction(async tx => {
        const fresh = await tx.get(row.ref);
        if (!fresh.exists || fresh.get('lease') !== lease || fresh.get('operationId') !== command.operationId) return;
        tx.update(row.ref, review ? {status: 'REVIEW', lease: FieldValue.delete(), leaseUntil: FieldValue.delete(),
          reviewAt: FieldValue.serverTimestamp(), reviewReason: 'UNCONFIRMED'} :
          {leaseUntil: clock() + Math.min(3600000, leaseMillis * 2 ** Math.min(command.attempts - 1, 5))});
      });
      return review ? 'review' : 'skipped';
    }
  }
  await db.runTransaction(async tx => {
    const fresh = await tx.get(row.ref);
    if (!fresh.exists || fresh.get('lease') !== lease || fresh.get('operationId') !== command.operationId) return;
    const outcome = {operationId: command.operationId, status: failure ? 'FAILED' : 'COMPLETED', result: failure ? null : result,
      error: failure ?? null, completedAt: FieldValue.serverTimestamp()};
    tx.update(row.ref, {...outcome, lease: FieldValue.delete(), leaseUntil: FieldValue.delete()});
    tx.set(db.doc(`economy_results/${command.userId}~${command.operationId}`), {...outcome, userId: command.userId, expiresAtMillis: clock() + 86400000});
  });
  return failure ? 'failed' : 'completed';
}

/** Scheduled recovery worker. The Firestore trigger handles newly-created rows immediately. */
export async function processQueue(db, auth, {clock = Date.now, limit = 30, leaseMillis = 120000, manualReview = false} = {}) {
  const stats = {completed: 0, failed: 0, review: 0, skipped: 0};
  const requests = db.collection('economy_requests');
  const rows = await readQueueRows(requests, {startedAt: clock(), limit, manualReview});
  for (const row of rows) stats[await processQueueRow(db, auth, row, {clock, leaseMillis, manualReview})]++;
  return stats;
}
