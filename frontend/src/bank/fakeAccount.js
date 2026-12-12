// Ana sayfadaki sahte hesap verisi: hesap sahibinin katılımcı koduna göre tohumlanır, yani aynı
// hesap her girişte aynı bakiye ve işlemleri gösterir (saldırgan da hedef hesabın verisini görür).
// Sunucuya gitmez, sunucudan gelmez. Tüm değerler kurgusal.

// FNV-1a (32 bit): metinden tohum
function hashText(text) {
  let h = 0x811c9dc5;
  for (let i = 0; i < text.length; i++) {
    h ^= text.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  return h >>> 0;
}

// mulberry32: tohumlu, [0, 1) üreten küçük PRNG
export function seededRandom(seedText) {
  let a = hashText(String(seedText));
  return function next() {
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

// Ana sayfa talimatının aradığı işlem: her hesapta mutlaka bir tane var
export const MARKET_DESCRIPTION = 'Market alışverişi';

const EXPENSE_POOL = [
  'Elektrik faturası', 'Su faturası', 'Telefon faturası', 'Kafe', 'Eczane', 'Akaryakıt',
  'Kitapçı', 'Toplu taşıma', 'Restoran', 'Giyim mağazası',
];

const TRANSACTION_COUNT = 6;

function randomAmount(rand, min, max) {
  return Math.round((min + rand() * (max - min)) * 100) / 100;
}

function isoDaysAgo(today, days) {
  const d = new Date(Date.UTC(today.getFullYear(), today.getMonth(), today.getDate()));
  d.setUTCDate(d.getUTCDate() - days);
  return d.toISOString().slice(0, 10);
}

/**
 * @param {string} accountCode hesap sahibinin (normalize edilmiş) katılımcı kodu
 * @param {Date} today işlem tarihleri bu güne göre geriye doğru üretilir
 */
export function fakeAccount(accountCode, today = new Date()) {
  const rand = seededRandom(`neuralbank:${accountCode}`);

  // "TR00 …": kontrol hanesi 00 hiçbir geçerli IBAN'da olmaz, yani bu numara gerçek bir hesaba denk gelemez
  let digits = '';
  for (let i = 0; i < 22; i++) digits += Math.floor(rand() * 10);
  const iban = `TR00${digits}`;

  const balance = randomAmount(rand, 4000, 40000);

  const descriptions = [MARKET_DESCRIPTION];
  const pool = [...EXPENSE_POOL];
  while (descriptions.length < TRANSACTION_COUNT - 1) {
    descriptions.push(pool.splice(Math.floor(rand() * pool.length), 1)[0]);
  }
  // Market alışverişini listede rastgele bir yere koy (hep en üstte olmasın)
  const marketIndex = Math.floor(rand() * descriptions.length);
  [descriptions[0], descriptions[marketIndex]] = [descriptions[marketIndex], descriptions[0]];

  const expenses = descriptions.map((description) => ({
    description,
    amount: -randomAmount(rand, 40, 1200),
  }));
  const income = { description: 'Maaş', amount: randomAmount(rand, 18000, 35000) };

  // Gelir listenin ortalarında; tarihler en yeniden eskiye
  const entries = [...expenses.slice(0, 2), income, ...expenses.slice(2)];
  let daysAgo = 0;
  const transactions = entries.map((entry, i) => {
    daysAgo += 1 + Math.floor(rand() * 4);
    return { id: `t${i}`, date: isoDaysAgo(today, daysAgo), ...entry };
  });

  return { iban, balance, transactions };
}

const TRY = new Intl.NumberFormat('tr-TR', { style: 'currency', currency: 'TRY' });

export function formatTRY(amount) {
  return TRY.format(amount);
}

// "TR001234…" → "TR00 1234 …"
export function formatIban(iban) {
  return iban.replace(/(.{4})(?=.)/g, '$1 ');
}

const DATE = new Intl.DateTimeFormat('tr-TR', { day: 'numeric', month: 'long', timeZone: 'UTC' });

export function formatDate(isoDate) {
  return DATE.format(new Date(`${isoDate}T00:00:00Z`));
}
