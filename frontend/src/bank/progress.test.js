import { describe, expect, test } from 'vitest';
import { progressText, trPossessive } from './progress';

const label = (t) => (t === 'STROOP' ? 'Stroop' : t);
const profile = (over) => ({
  completedSessions: 1, requiredSessions: 5, profileReady: false, completedNow: false, incompleteTests: [], ...over,
});

describe('trPossessive', () => {
  test.each([[0, "0'ı"], [1, "1'i"], [2, "2'si"], [3, "3'ü"], [4, "4'ü"], [5, "5'i"], [6, "6'sı"], [9, "9'u"],
    [10, "10'u"], [20, "20'si"], [40, "40'ı"], [100, "100'ü"], [1000, "1000'i"], [12, "12'si"]])('%i → %s', (n, s) => {
    expect(trPossessive(n)).toBe(s);
  });
});

describe('progressText', () => {
  test('profil yoksa null', () => {
    expect(progressText(null, 'tr', label)).toBeNull();
  });

  test('1. oturum', () => {
    expect(progressText(profile({}), 'tr', label).summary).toBe('Profil için 5 oturumdan 1\'i tamamlandı, 4 oturum kaldı.');
    expect(progressText(profile({}), 'en', label).summary)
      .toBe('1 of the 5 sessions needed for your profile is complete; 4 sessions to go.');
  });

  test('4. oturum', () => {
    expect(progressText(profile({ completedSessions: 4 }), 'tr', label).summary)
      .toBe('Profil için 5 oturumdan 4\'ü tamamlandı, 1 oturum kaldı.');
    expect(progressText(profile({ completedSessions: 4 }), 'en', label).summary)
      .toBe('4 of the 5 sessions needed for your profile are complete; 1 session to go.');
  });

  test('5. oturum: profil oluştu', () => {
    const p = profile({ completedSessions: 5, profileReady: true, completedNow: true });
    expect(progressText(p, 'tr', label).summary)
      .toBe('Profiliniz oluştu. Bundan sonraki oturumlar profilinizle karşılaştırılacak.');
    expect(progressText(p, 'en', label).summary).toMatch(/^Your profile has been created\./);
  });

  test('profil önceden hazır', () => {
    const p = profile({ completedSessions: 5, profileReady: true });
    expect(progressText(p, 'tr', label).summary).toBe('Profiliniz hazır; bu oturum profilinizle karşılaştırıldı.');
  });

  test('atlanan ve eksik kalan Stroop ayrıca belirtilir', () => {
    const skipped = profile({ incompleteTests: [{ test: 'STROOP', completedSessions: 0, skippedThisSession: true }] });
    expect(progressText(skipped, 'tr', label).tests)
      .toEqual(['Stroop bu oturumda atlandığı için profilin bu bölümü eksik kaldı (5 oturumdan 0\'ı tamamlandı).']);
    expect(progressText(skipped, 'en', label).tests[0]).toMatch(/^Stroop was skipped in this session/);
    const behind = profile({ completedSessions: 5, profileReady: true, completedNow: true,
      incompleteTests: [{ test: 'STROOP', completedSessions: 4, skippedThisSession: false }] });
    expect(progressText(behind, 'tr', label).tests)
      .toEqual(['Profilin Stroop bölümü eksik: 5 oturumdan 4\'ü tamamlandı.']);
  });
});
