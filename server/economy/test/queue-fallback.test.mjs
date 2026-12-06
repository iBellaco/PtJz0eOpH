import assert from 'node:assert/strict';
import test from 'node:test';
import {processQueueRow, readQueueRows} from '../queue.mjs';

test('missing composite indexes use a bounded fallback and exclude active leases', async () => {
  const row = (id, status, createdAt, leaseUntil) => ({
    id,
    get: field => field === 'createdAt' ? {toMillis: () => createdAt} : field === 'leaseUntil' ? leaseUntil : status
  });
  const rows = [row('new', 'PENDING', 300), row('unexpired', 'PROCESSING', 50, 1000),
    row('old', 'PENDING', 100), row('expired', 'PROCESSING', 150, 0), row('review', 'REVIEW', 80)];
  const requests = {
    where(field, operator, status) {
      assert.equal(field, 'status');
      assert.equal(operator, '==');
      return {
        orderBy() { throw Object.assign(new Error('missing composite index'), {code: 9}); },
        limit(received) { assert.equal(received, 2); return {get: async () => ({docs: rows.filter(entry => entry.get('status') === status)})}; },
        get: async () => ({docs: rows.filter(entry => entry.get('status') === status)})
      };
    }
  };
  const selected = await readQueueRows(requests, {startedAt: 500, limit: 2, manualReview: false});
  assert.deepEqual(selected.map(entry => entry.id), ['old', 'expired']);
});

test('a delayed trigger does not claim a replacement operation', async () => {
  const ref = {id: 'legacy'};
  const db = {
    runTransaction: callback => callback({
      get: async () => ({data: () => ({operationId: 'replacement', status: 'PENDING'})}),
      update: () => assert.fail('an event for the previous request must not claim the new request')
    })
  };
  assert.equal(await processQueueRow(db, {}, {ref}, {expectedOperationId: 'original'}), 'skipped');
});
