import { useReducer, useState, type FormEvent } from 'react';
import { countCharacters, generateDraft, messageLimit, validateMessage, type TicketDraft } from './api';
import { canConfirm, hasPreservedDraft, initialReview, reviewReducer } from './review';

const sampleMessage = '我们上个月买的标签打印机总是断连，订单号是 SO-1042，明早仓库要发货。能直接换一台吗？';
const sampleDraft: TicketDraft = {
  summary: '订单 SO-1042 的标签打印机频繁断连，影响明早发货，客户询问能否换货。',
  missingInformation: ['设备型号', '连接方式'],
  replyDraft: '您好，了解到断连可能影响您明早的发货。请补充设备型号和连接方式，我们会先核对订单 SO-1042 和设备情况，再告知处理方案。',
};

type Analysis = { message: string; result: TicketDraft; sample: boolean };

/**
 * 本页面是售后工作台的客服操作入口。页面分别保存客户原文、模型分析、人工编辑稿和待采用的候选稿。后端接收原文并返回摘要、待补信息和回复草稿。原文修改后，旧草稿保留并显示来源，需审核或采用新候选后才能确认。确认后展示当时的回复。页面仅使用虚构资料做演示，不持有模型密钥，不发送回复或执行换货。
 */
export function App() {
  // 以空白审核状态创建页面，随后按操作更新。
  const [review, dispatch] = useReducer(reviewReducer, initialReview);
  const { message, draft, draftSource, candidate, confirmed } = review;
  const preserved = hasPreservedDraft(review);
  const [analysis, setAnalysis] = useState<Analysis | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  function applyResult(result: TicketDraft, original: string, sample: boolean) {
    // 用请求时的原文和响应创建分析记录。
    setAnalysis({ result, message: original, sample });
    dispatch({ type: 'model-draft', message: original, draft: result.replyDraft });
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      applyResult(await generateDraft(message), message, false);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '生成失败，请重试。');
    } finally {
      setBusy(false);
    }
  }

  function loadSample() {
    dispatch({ type: 'set-message', message: sampleMessage });
    setError('');
    applyResult(sampleDraft, sampleMessage, true);
  }

  return (
    <main>
      <header className="page-header">
        <p className="eyebrow">Enterprise AI Workspace</p>
        <h1>售后工单工作台</h1>
        <p>整理客户问题、检查缺失信息，并确认最终回复。</p>
      </header>
      <aside className="notice">教学演示，请勿输入真实客户资料。</aside>
      <div className="workspace">
        <form className="panel" onSubmit={submit} aria-busy={busy}>
          <div className="section-heading">
            <h2><label htmlFor="customer-message">客户原文</label></h2>
            <button className="secondary" type="button" disabled={busy} onClick={loadSample}>加载虚构示例</button>
          </div>
          <textarea id="customer-message" value={message} onChange={event => dispatch({ type: 'set-message', message: event.target.value })}
            placeholder="粘贴一段虚构的售后工单…" rows={10} disabled={busy} />
          <div className="form-footer">
            <small>{countCharacters(message).toLocaleString('zh-CN')} / {messageLimit.toLocaleString('zh-CN')} 字</small>
            <button type="submit" disabled={busy}>{busy ? '生成中…' : '生成草稿'}</button>
          </div>
          {error && <p role="alert" className="error">{error}</p>}
        </form>

        <section className="panel results" aria-label="分析与回复">
          <div className="section-heading">
            <h2>工单分析</h2>
            {analysis?.sample && <span className="badge">示例响应</span>}
          </div>
          {analysis ? (
            <>
              {analysis.message !== message && <p className="notice">此分析对应上一次提交的原文。</p>}
              <h3>问题摘要</h3>
              <p>{analysis.result.summary}</p>
              <h3>待补信息</h3>
              {analysis.result.missingInformation.length > 0 ? (
                <ul>{analysis.result.missingInformation.map((item, index) => <li key={index}>{item}</li>)}</ul>
              ) : <p>没有需要补充的信息。</p>}
            </>
          ) : <p className="subtle">加载示例或生成草稿后，在这里查看摘要和待补信息。</p>}
          <hr />
          <h3><label htmlFor="reply-draft">回复草稿</label></h3>
          {preserved && (
            <div className="notice">
              <p>这份草稿来自修改前的原文。请核对后确认沿用，或采用新候选。</p>
              <details>
                <summary>查看旧稿对应的原文</summary>
                <p className="reply-text">{draftSource || '起草时未填写原文。'}</p>
              </details>
              <button className="secondary" type="button" disabled={busy || validateMessage(message) !== null}
                onClick={() => dispatch({ type: 'review-preserved' })}>审核并沿用旧稿</button>
            </div>
          )}
          {candidate !== null && (
            <div className="candidate">
              <details>
                <summary>查看新候选草稿</summary>
                <p className="reply-text">{candidate}</p>
              </details>
              <button type="button" className="secondary" disabled={busy}
                onClick={() => dispatch({ type: 'adopt-candidate' })}>采用新草稿</button>
            </div>
          )}
          <textarea id="reply-draft" rows={8} value={draft} onChange={event =>
            dispatch({ type: 'edit-draft', draft: event.target.value })
          } placeholder="可以直接手写回复…" disabled={busy} />
          <div className="review-actions">
            <span role="status">{confirmed ? '已确认' : '待确认'}</span>
            <button type="button" disabled={busy || !canConfirm(review)}
              onClick={() => dispatch({ type: 'confirm' })}>确认最终回复</button>
          </div>
          {confirmed && (
            <section className="confirmed-reply" aria-label="已确认的最终回复">
              <h3>最终回复</h3>
              <p className="reply-text">{confirmed.reply}</p>
            </section>
          )}
          <small className="subtle">确认仅在当前页面有效，不会发送回复或提交换货。</small>
        </section>
      </div>
    </main>
  );
}
