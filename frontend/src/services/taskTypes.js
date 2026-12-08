// Görev tiplerinin ekranda gösterilen adları. Listede olmayan tip olduğu gibi gösterilir.
const TASK_TYPE_LABELS = Object.freeze({
  CODE_ENTRY: 'Kod girişi',
  TYPING: 'Klavye testi',
  MOUSE: 'Fare testi',
});

export function taskTypeLabel(taskType) {
  return TASK_TYPE_LABELS[taskType] ?? taskType;
}
