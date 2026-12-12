import assert from 'node:assert/strict';
import test from 'node:test';
import { canConfirm, hasPreservedDraft, initialReview, reviewReducer } from './review.ts';

const message = 'SO-1042 打印机断连，明早要发货。';
const manual = '您好，我们核实后会告知处理方案。';
const revised = '您好，请提供连接方式。';
const input = reviewReducer(initialReview, { type: 'set-message', message });
const ready = reviewReducer(input, { type: 'edit-draft', draft: manual });
const confirmed = reviewReducer(ready, { type: 'confirm' });

test('confirmation records the original and exact reply', () => {
  assert.equal(canConfirm(ready), true);
  assert.deepEqual(confirmed.confirmed, { message, reply: manual });
  assert.equal(canConfirm(confirmed), false);
});

test('blank reply or missing or oversized source cannot be confirmed', () => {
  assert.equal(canConfirm(input), false);
  assert.equal(canConfirm({ ...ready, draft: '  ' }), false);
  assert.equal(canConfirm({ ...ready, message: '' }), false);
  assert.equal(canConfirm({ ...ready, message: '📦'.repeat(4_001) }), false);
});

test('editing and reverting the draft requires a new confirmation', () => {
  const changed = reviewReducer(confirmed, { type: 'edit-draft', draft: revised });
  assert.equal(changed.confirmed, null);
  const reverted = reviewReducer(changed, { type: 'edit-draft', draft: manual });
  assert.equal(reverted.confirmed, null);
  assert.equal(canConfirm(reverted), true);
});

test('editing the source removes confirmation and stale candidates without erasing the draft', () => {
  const withCandidate = reviewReducer(confirmed, { type: 'model-draft', message, draft: revised });
  const changed = reviewReducer(withCandidate, { type: 'set-message', message: message + '客户补充了设备型号。' });
  assert.equal(changed.confirmed, null);
  assert.equal(changed.candidate, null);
  assert.equal(changed.draft, manual);
  assert.equal(changed.draftSource, message);
  assert.equal(canConfirm(changed), false);
  assert.equal(reviewReducer(changed, { type: 'model-draft', message, draft: revised }), changed);
});

test('preserved draft requires explicit review against the current source before confirmation', () => {
  const newMessage = message + '补充了型号。';
  const changed = reviewReducer(confirmed, { type: 'set-message', message: newMessage });
  const edited = reviewReducer(changed, { type: 'edit-draft', draft: revised });
  assert.equal(hasPreservedDraft(edited), true);
  assert.equal(canConfirm(edited), false);
  assert.equal(reviewReducer(edited, { type: 'confirm' }), edited);
  const reviewed = reviewReducer(edited, { type: 'review-preserved' });
  assert.equal(canConfirm(reviewed), true);
  assert.deepEqual(reviewReducer(reviewed, { type: 'confirm' }).confirmed, { message: newMessage, reply: revised });
});

test('adopting a candidate binds it to the updated source', () => {
  const newMessage = message + '补充了型号。';
  const changed = reviewReducer(confirmed, { type: 'set-message', message: newMessage });
  const generated = reviewReducer(changed, { type: 'model-draft', message: newMessage, draft: revised });
  assert.equal(generated.draft, manual);
  assert.equal(canConfirm(generated), false);
  const adopted = reviewReducer(generated, { type: 'adopt-candidate' });
  assert.equal(adopted.draftSource, newMessage);
  assert.deepEqual(reviewReducer(adopted, { type: 'confirm' }).confirmed, { message: newMessage, reply: revised });
});

test('new candidate leaves confirmed content unchanged until adopted', () => {
  const updated = reviewReducer(confirmed, { type: 'model-draft', message, draft: revised });
  assert.equal(updated.confirmed, confirmed.confirmed);
  assert.equal(updated.draft, manual);
  assert.equal(updated.candidate, revised);
  const adopted = reviewReducer(updated, { type: 'adopt-candidate' });
  assert.equal(adopted.draft, revised);
  assert.equal(adopted.confirmed, null);
  assert.equal(adopted.candidate, null);
});

test('the first generated draft can populate an untouched editor', () => {
  const generated = reviewReducer(input, { type: 'model-draft', message, draft: revised });
  assert.equal(generated.draft, revised);
  assert.equal(generated.confirmed, null);
  assert.equal(generated.candidate, null);
});
