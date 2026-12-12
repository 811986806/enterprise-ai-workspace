import { validateMessage } from './api.ts';

type ConfirmedReply = Readonly<{ message: string; reply: string }>;

export type ReviewState = {
  message: string;
  draft: string;
  draftSource: string | null;
  edited: boolean;
  candidate: string | null;
  confirmed: ConfirmedReply | null;
};

// 初始化本页的工单、草稿、候选和确认状态。
export const initialReview: ReviewState = {
  message: '',
  draft: '',
  draftSource: null,
  edited: false,
  candidate: null,
  confirmed: null,
};

type ReviewAction =
  | { type: 'set-message'; message: string }
  | { type: 'edit-draft'; draft: string }
  | { type: 'model-draft'; message: string; draft: string }
  | { type: 'adopt-candidate' }
  | { type: 'review-preserved' }
  | { type: 'confirm' };

export function hasPreservedDraft(state: ReviewState): boolean {
  return state.draftSource !== null && state.draftSource !== state.message && state.draft.trim().length > 0;
}

export function canConfirm(state: ReviewState): boolean {
  return !state.confirmed && state.draftSource === state.message
    && !validateMessage(state.message) && state.draft.trim().length > 0;
}

export function reviewReducer(state: ReviewState, action: ReviewAction): ReviewState {
  switch (action.type) {
    case 'set-message':
      if (action.message === state.message) return state;
      return {
        ...state, message: action.message, candidate: null, confirmed: null,
        edited: state.edited || state.confirmed !== null,
      };
    case 'edit-draft':
      if (action.draft === state.draft) return state;
      return {
        ...state, draft: action.draft, edited: true, confirmed: null,
        draftSource: action.draft.trim() ? state.draftSource ?? state.message : null,
      };
    case 'model-draft':
      if (action.message !== state.message) return state;
      if (state.edited || state.confirmed || hasPreservedDraft(state)) return { ...state, candidate: action.draft };
      return { ...state, draft: action.draft, draftSource: action.message, candidate: null };
    case 'adopt-candidate':
      if (state.candidate === null) return state;
      return { ...state, draft: state.candidate, draftSource: state.message, edited: false, candidate: null, confirmed: null };
    case 'review-preserved':
      if (!hasPreservedDraft(state) || validateMessage(state.message)) return state;
      return { ...state, draftSource: state.message, edited: true };
    case 'confirm':
      if (!canConfirm(state)) return state;
      // 用当前原文和回复创建确认快照。
      return { ...state, confirmed: { message: state.message, reply: state.draft } };
  }
}
