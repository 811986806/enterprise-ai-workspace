import { validateMessage } from './api.ts';

type ConfirmedReply = Readonly<{ message: string; reply: string }>;

export type ReviewState = {
  message: string;
  draft: string;
  edited: boolean;
  candidate: string | null;
  confirmed: ConfirmedReply | null;
};

// 初始化本页的工单、草稿、候选和确认状态。
export const initialReview: ReviewState = {
  message: '',
  draft: '',
  edited: false,
  candidate: null,
  confirmed: null,
};

type ReviewAction =
  | { type: 'set-message'; message: string }
  | { type: 'edit-draft'; draft: string }
  | { type: 'model-draft'; message: string; draft: string }
  | { type: 'adopt-candidate' }
  | { type: 'confirm' };

export function canConfirm(state: ReviewState): boolean {
  return !state.confirmed && !validateMessage(state.message) && state.draft.trim().length > 0;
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
      return { ...state, draft: action.draft, edited: true, confirmed: null };
    case 'model-draft':
      if (action.message !== state.message) return state;
      if (state.edited || state.confirmed) return { ...state, candidate: action.draft };
      return { ...state, draft: action.draft, candidate: null };
    case 'adopt-candidate':
      if (state.candidate === null) return state;
      return { ...state, draft: state.candidate, edited: false, candidate: null, confirmed: null };
    case 'confirm':
      if (!canConfirm(state)) return state;
      // 用当前原文和回复创建确认快照。
      return { ...state, confirmed: { message: state.message, reply: state.draft } };
  }
}