import { describe, expect, test } from 'vitest';
import { profileCard, trPossessive } from './progress';

const profile = (over) => ({
  completedSessions: 1, requiredSessions: 5, profileReady: false, completedNow: false, incompleteTests: [], ...over,
});
const SKIPPED = [{ test: 'STROOP', completedSessions: 0, skippedThisSession: true }];

describe('trPossessive', () => {
  test.each([[0, "0'ı"], [1, "1'i"], [2, "2'si"], [3, "3'ü"], [4, "4'ü"], [5, "5'i"], [6, "6'sı"], [9, "9'u"],
    [10, "10'u"], [20, "20'si"], [40, "40'ı"], [100, "100'ü"], [1000, "1000'i"], [12, "12'si"]])('%i → %s', (n, s) => {
    expect(trPossessive(n)).toBe(s);
  });
});

describe('profileCard', () => {
  test('profil yoksa null', () => {
    expect(profileCard(null, 'tr')).toBeNull();
    expect(profileCard({}, 'tr')).toBeNull();
  });

  test('1. oturum', () => {
    expect(profileCard(profile({}), 'tr')).toEqual({
      ready: false, title: 'Profiliniz', count: '1 / 5 oturum', done: 1, total: 5,
      hint: '4 oturum daha yapınca profiliniz oluşacak.', progressLabel: '5 oturumdan 1\'i tamamlandı', note: null,
    });
    expect(profileCard(profile({}), 'en')).toMatchObject({
      title: 'Your profile', count: '1 / 5 sessions', hint: 'Your profile will be created after 4 more sessions.',
      progressLabel: '1 of 5 sessions completed',
    });
  });

  test('4. oturum', () => {
    expect(profileCard(profile({ completedSessions: 4 }), 'tr')).toMatchObject({
      count: '4 / 5 oturum', done: 4, hint: '1 oturum daha yapınca profiliniz oluşacak.',
    });
    expect(profileCard(profile({ completedSessions: 4 }), 'en').hint)
      .toBe('Your profile will be created after 1 more session.');
  });

  test('5. oturum: tüm noktalar dolu, profil oluştu', () => {
    const card = profileCard(profile({ completedSessions: 5, profileReady: true, completedNow: true }), 'tr');
    expect(card).toMatchObject({
      ready: true, title: 'Profiliniz oluştu', count: '5 / 5 oturum', done: 5,
      hint: 'Bundan sonraki oturumlar profilinizle karşılaştırılacak.',
    });
    expect(profileCard(profile({ completedSessions: 5, profileReady: true, completedNow: true }), 'en'))
      .toMatchObject({ title: 'Your profile has been created',
        hint: 'From now on, your sessions will be compared with your profile.' });
  });

  test('sonraki oturumlar: profil hazır', () => {
    expect(profileCard(profile({ completedSessions: 5, profileReady: true }), 'tr'))
      .toMatchObject({ title: 'Profiliniz hazır', hint: 'Bu oturum profilinizle karşılaştırıldı.', done: 5 });
  });

  test('Stroop bu oturumda atlandıysa küçük not; "eksik" ya da "0\'ı" denmez', () => {
    const card = profileCard(profile({ incompleteTests: SKIPPED }), 'tr');
    expect(card.note).toBe('Stroop\'u atladığınız için profiliniz Stroop olmadan kurulacak.');
    expect(JSON.stringify(card)).not.toMatch(/eksik|0'ı/);
    expect(profileCard(profile({ incompleteTests: SKIPPED }), 'en').note)
      .toBe('Because you skipped Stroop, your profile will be built without it.');
    expect(profileCard(profile({ completedSessions: 5, profileReady: true, completedNow: true,
      incompleteTests: SKIPPED }), 'tr').note).toBe('Stroop\'u atladığınız için profiliniz Stroop olmadan kuruldu.');
  });

  test('Stroop bu oturumda yapıldıysa not yok', () => {
    const behind = [{ test: 'STROOP', completedSessions: 3, skippedThisSession: false }];
    expect(profileCard(profile({ completedSessions: 4, incompleteTests: behind }), 'tr').note).toBeNull();
  });
});
