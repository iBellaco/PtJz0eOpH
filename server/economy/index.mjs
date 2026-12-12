import {initializeApp} from 'firebase-admin/app';
import {getFirestore} from 'firebase-admin/firestore';
import {getAuth} from 'firebase-admin/auth';
import {onCall, HttpsError} from 'firebase-functions/v2/https';
import {onSchedule} from 'firebase-functions/v2/scheduler';
import {onDocumentCreated, onDocumentUpdated, onDocumentWritten} from 'firebase-functions/v2/firestore';
import {executeEconomy, resolvePremiumSubscription} from './service.mjs';
import {autoActivateLegacyPremiumSubscriptions} from './maintenance.mjs';
import {processQueue, processQueueRow} from './queue.mjs';
import {EconomyError} from './policy.mjs';
initializeApp();
export const coachEconomy = onCall({region: 'us-central1', minInstances: 1, maxInstances: 10, timeoutSeconds: 60, memory: '256MiB'}, async request => {
  try { return await executeEconomy(getFirestore(), request.auth, request.data); }
  catch (error) {
    if (error instanceof EconomyError) throw new HttpsError(error.code, error.message);
    console.error('Economy operation failed:', error.code ?? 'internal');
    throw new HttpsError('internal', 'No se pudo completar la operación. Reintenta con el mismo identificador.');
  }
});

// Queue fallback is event-driven so a temporary callable outage does not delay
// essence grants, inbox notices, or sponsor decisions until the recovery cron.
// Firebase also owns recovery so this service can run without GitHub Actions.
export const processEconomyRequest = onDocumentCreated({
  document: 'economy_requests/{requestId}',
  region: 'us-central1',
  minInstances: 1,
  timeoutSeconds: 60,
  memory: '256MiB',
  retry: true
}, async event => {
  const snapshot = event.data;
  if (!snapshot?.exists) return;
  await processQueueRow(getFirestore(), getAuth(), snapshot, {expectedOperationId: snapshot.get('operationId')});
});

// Legacy clients can replace their per-user document after a request completes.
export const processReplacedEconomyRequest = onDocumentUpdated({
  document: 'economy_requests/{requestId}',
  region: 'us-central1',
  timeoutSeconds: 60,
  memory: '256MiB',
  retry: true
}, async event => {
  const before = event.data?.before;
  const after = event.data?.after;
  if (after?.get('status') !== 'PENDING' || before?.get('operationId') === after.get('operationId')) return;
  await processQueueRow(getFirestore(), getAuth(), after, {expectedOperationId: after.get('operationId')});
});

// Keep the old administration-report trigger only for legacy records. New
// purchases are already settled atomically by the callable and never wait for
// an administrative decision.
export const resolvePremiumSupportReport = onDocumentUpdated({
  document: 'support_reports/{reportId}',
  region: 'us-central1',
  timeoutSeconds: 60,
  memory: '256MiB',
  retry: true
}, async event => {
  const before = event.data?.before;
  const after = event.data?.after;
  if (!after?.exists || before?.get('status') === after.get('status')) return;
  const tag = String(after.get('tag') ?? after.get('type') ?? '').trim().toUpperCase();
  if (!['SUSCRIPCION', 'SUSCRIPCIÓN', 'SUBSCRIPTION', 'ASSINATURA'].includes(tag)) return;
  const status = String(after.get('status') ?? '').trim().toUpperCase();
  if (!['ACCEPTED', 'REJECTED'].includes(status) || after.get('premiumDecisionAtMillis')) return;
  const subscriptionId = String(after.get('subscriptionId') ?? after.id.replace(/^subscription_/, ''));
  const reason = String(after.get('resolutionReason') ?? after.get('rejectionReason') ?? '').trim().slice(0, 1000);
  await resolvePremiumSubscription(getFirestore(), subscriptionId, status === 'ACCEPTED', Date.now(),
    `support_${after.id}_${status.toLowerCase()}`, {allowMissing: true, reason});
});

// Drain requests that predate the trigger and recover abandoned leases.
export const recoverEconomyRequests = onSchedule({
  schedule: 'every 1 minutes',
  region: 'us-central1',
  timeoutSeconds: 120,
  maxInstances: 1,
  memory: '256MiB'
}, async () => {
  await processQueue(getFirestore(), getAuth());
  await autoActivateLegacyPremiumSubscriptions(getFirestore());
});

export const syncModerationDirectory = onDocumentWritten({document: 'users/{uid}', region: 'us-central1', retry: true}, async event => {
  const {syncModerationProfile} = await import('./profile-projection.mjs');
  await syncModerationProfile(getFirestore(), event.params.uid);
});
