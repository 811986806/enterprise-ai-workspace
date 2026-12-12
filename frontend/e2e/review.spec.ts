import { expect, test } from '@playwright/test';

const original = '虚构工单 A：打印机断连。';
const updated = '虚构工单 B：扫描仪无法连接。';
const oldDraft = '请提供打印机型号。';
const newDraft = '请提供扫描仪型号。';

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await page.getByLabel('客户原文').fill(original);
  await page.getByLabel('回复草稿').fill(oldDraft);
  await page.getByRole('button', { name: '确认最终回复' }).click();
  await expect(page.getByRole('region', { name: '已确认的最终回复' })).toContainText(oldDraft);

  await page.getByLabel('客户原文').fill(updated);
  await expect(page.getByLabel('回复草稿')).toHaveValue(oldDraft);
  await expect(page.getByRole('button', { name: '确认最终回复' })).toBeDisabled();
  await expect(page.getByRole('region', { name: '已确认的最终回复' })).toHaveCount(0);
});

test('shows the previous source and requires review before confirming the retained reply', async ({ page }) => {
  await page.getByText('查看旧稿对应的原文').click();
  await expect(page.getByText(original, { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '审核并沿用旧稿' }).click();
  await expect(page.getByRole('button', { name: '确认最终回复' })).toBeEnabled();
  await page.getByRole('button', { name: '确认最终回复' }).click();
  await expect(page.getByRole('region', { name: '已确认的最终回复' })).toContainText(oldDraft);
});

test('allows a new candidate to replace the retained reply after adoption', async ({ page }) => {
  await page.route('**/api/ticket-drafts', async route => {
    expect(route.request().postDataJSON()).toEqual({ customerMessage: updated });
    await route.fulfill({ json: { summary: '扫描仪断连', missingInformation: ['型号'], replyDraft: newDraft } });
  });
  await page.getByRole('button', { name: '生成草稿' }).click();
  await page.getByText('查看新候选草稿').click();
  await expect(page.getByText(newDraft, { exact: true })).toBeVisible();
  await expect(page.getByLabel('回复草稿')).toHaveValue(oldDraft);
  await expect(page.getByRole('button', { name: '确认最终回复' })).toBeDisabled();

  await page.getByRole('button', { name: '采用新草稿' }).click();
  await expect(page.getByLabel('回复草稿')).toHaveValue(newDraft);
  await page.getByRole('button', { name: '确认最终回复' }).click();
  await expect(page.getByRole('region', { name: '已确认的最终回复' })).toContainText(newDraft);
});
