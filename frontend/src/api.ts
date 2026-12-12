// 初始化与后端一致的工单字数上限。
export const messageLimit = 4_000;

export type TicketDraft = {
  summary: string;
  missingInformation: string[];
  replyDraft: string;
};

const labels: Record<number, string> = {
  400: '请检查工单原文，内容不能为空或超过 4,000 字。',
  413: '请求内容过大，请缩短工单原文。',
  415: '请求格式不受支持，请重新打开页面后重试。',
  502: '生成失败。你可以重试，或继续手写回复。',
  503: '模型未启用，可以继续手写回复。',
  504: '生成超时。你可以重试，或继续手写回复。',
};

export function countCharacters(message: string): number {
  return Array.from(message).length;
}

export function validateMessage(message: string): string | null {
  return !message.trim() || countCharacters(message) > messageLimit ? labels[400] : null;
}

export async function generateDraft(message: string, send: typeof fetch = fetch): Promise<TicketDraft> {
  const validation = validateMessage(message);
  if (validation) throw new Error(validation);

  let response: Response;
  try {
    // 用原文创建 JSON 请求，交给相对路径的后端接口。
    response = await send('/api/ticket-drafts', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ customerMessage: message }),
    });
  } catch {
    throw new Error('无法连接后端。你的原文和草稿仍然保留。');
  }

  if (!response.ok) {
    if (response.status === 503) {
      const error: unknown = await response.json().catch(() => null);
      if (error && typeof error === 'object' && 'code' in error && error.code === 'MODEL_BUSY') {
        throw new Error('模型正在处理其他工单，请稍后重试。你的原文和草稿仍然保留。');
      }
    }
    throw new Error(labels[response.status] ?? '服务暂不可用，请稍后重试。');
  }

  let result: unknown;
  try {
    result = await response.json();
  } catch {
    throw new Error(labels[502]);
  }
  if (!isTicketDraft(result)) throw new Error(labels[502]);
  return result;
}

function isTicketDraft(value: unknown): value is TicketDraft {
  if (!value || typeof value !== 'object') return false;
  const draft = value as Partial<TicketDraft>;
  return typeof draft.summary === 'string' && draft.summary.trim().length > 0
    && Array.isArray(draft.missingInformation)
    && draft.missingInformation.every(item => typeof item === 'string' && item.trim().length > 0)
    && typeof draft.replyDraft === 'string' && draft.replyDraft.trim().length > 0;
}
