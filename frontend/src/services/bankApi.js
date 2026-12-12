// NeuralBank API'sine tek giriş noktası (docs/API.md). Ekranlar yalnızca buradan import eder.
// Şimdilik bellek içi mock; 5. adımda gerçek istemci aynı adlarla buradan dışa aktarılacak.
export {
  IS_MOCK,
  register,
  login,
  startSegment,
  completeSegment,
  submitTransfer,
  startStepUp,
  verifyStepUp,
  endBankSession,
  getRisk,
  syncEvents,
} from './bankApi.mock.js';
