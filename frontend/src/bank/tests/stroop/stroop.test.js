import { expect, test } from 'vitest';
import { COLORS, COLOR_ORDER, KEY_COLORS, PRACTICE, TRIALS, responseValue, stimulusValue } from './stroop';

test('asıl dizi dengeli: her renk 10 kez, yarısı uyumlu; art arda aynı renk ya da kelime yok', () => {
  expect(TRIALS).toHaveLength(40);
  expect(TRIALS.filter((t) => t.congruent)).toHaveLength(20);
  for (const c of COLOR_ORDER) {
    expect(TRIALS.filter((t) => t.ink === c)).toHaveLength(10);
    expect(TRIALS.filter((t) => t.ink === c && t.congruent)).toHaveLength(5);
  }
  for (const seq of [PRACTICE, TRIALS]) {
    for (let i = 1; i < seq.length; i++) {
      expect(seq[i].ink).not.toBe(seq[i - 1].ink);
      expect(seq[i].word).not.toBe(seq[i - 1].word);
    }
    for (let i = 3; i < seq.length; i++) {
      const run = seq.slice(i - 3, i + 1).map((t) => t.congruent);
      expect(run.every(Boolean) || run.every((x) => !x)).toBe(false);
    }
    expect(seq.every((t) => t.iti >= 300 && t.iti <= 700)).toBe(true);
  }
  expect(PRACTICE).toHaveLength(8);
});

test('tuşlar D F J K, olay değerleri backend biçiminde', () => {
  expect(KEY_COLORS).toEqual({ KeyD: 'R', KeyF: 'G', KeyJ: 'B', KeyK: 'Y' });
  expect(COLORS.Y.word).toBe('SARI');
  const trial = TRIALS[1];   // YB: SARI mavi
  expect(stimulusValue('T', 1, trial)).toBe('T:1:Y:B');
  expect(responseValue('T', 1, trial, 'B')).toBe('T:1:B:1');
  expect(responseValue('T', 1, trial, 'Y')).toBe('T:1:Y:0');
});
