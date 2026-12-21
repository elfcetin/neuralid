import { expect, test } from 'vitest';
import { COLORS, COLOR_ORDER, KEY_COLORS, PRACTICE, TRIALS, responseValue, stimulusValue } from './stroop';

test('asıl dizi dengeli: 24 deneme, her renk ve kelime 6 kez, yarısı uyumlu; art arda aynı renk ya da kelime yok', () => {
  expect(TRIALS).toHaveLength(24);
  expect(TRIALS.filter((t) => t.congruent)).toHaveLength(12);
  for (const c of COLOR_ORDER) {
    expect(TRIALS.filter((t) => t.ink === c)).toHaveLength(6);
    expect(TRIALS.filter((t) => t.ink === c && t.congruent)).toHaveLength(3);
    expect(TRIALS.filter((t) => t.word === c)).toHaveLength(6);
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
  const trial = TRIALS[2];   // RY: KIRMIZI sarı
  expect(stimulusValue('T', 2, trial)).toBe('T:2:R:Y');
  expect(responseValue('T', 2, trial, 'Y')).toBe('T:2:Y:1');
  expect(responseValue('T', 2, trial, 'R')).toBe('T:2:R:0');
});
