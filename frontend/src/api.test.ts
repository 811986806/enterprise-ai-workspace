import assert from 'node:assert/strict';
import test from 'node:test';
import { generateDraft, validateMessage } from './api.ts';

test('sends only customerMessage to the relative API and accepts an empty array', async () => {
  const output = { summary: '摘要', missingInformation: [], replyDraft: '回复' };
  const result = await generateDraft('虚构工单', async (url, options) => {
    assert.equal(url, '/api/ticket-drafts');
    assert.equal(options?.method, 'POST');
    assert.deepEqual(JSON.parse(String(options?.body)), { customerMessage: '虚构工单' });
    return Response.json(output);
  });
  assert.deepEqual(result, output);
});

test('validates code points and avoids network on blank input', async () => {
  assert.equal(validateMessage('📦'.repeat(4_000)), null);
  assert.ok(validateMessage('📦'.repeat(4_001)));
  let called = false;
  await assert.rejects(generateDraft(' ', async () => {
    called = true;
    throw new Error('unexpected request');
  }), /检查工单原文/);
  assert.equal(called, false);
});

for (const [status, label] of [
  [400, /检查工单原文/], [413, /请求内容过大/], [415, /请求格式不受支持/],
  [502, /生成失败/], [503, /模型未启用/], [504, /生成超时/],
] as const) {
  test('maps HTTP ' + status + ' to a safe local message', async () => {
    await assert.rejects(generateDraft('虚构工单', async () => new Response('internal detail', { status })), label);
  });
}

test('distinguishes busy from disabled without exposing server detail', async () => {
  await assert.rejects(generateDraft('虚构工单', async () =>
    Response.json({ code: 'MODEL_BUSY', detail: 'internal detail' }, { status: 503 })),
  { message: '模型正在处理其他工单，请稍后重试。你的原文和草稿仍然保留。' });
});

test('rejects an incomplete success response', async () => {
  await assert.rejects(generateDraft('虚构工单', async () => Response.json({ summary: '缺字段' })), /生成失败/);
});

test('shows a local error when the backend is unreachable', async () => {
  await assert.rejects(generateDraft('虚构工单', async () => { throw new TypeError('offline'); }), /无法连接后端/);
});
