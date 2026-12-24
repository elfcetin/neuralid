import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError } from '../services/apiClient.js';
import * as adminApi from '../services/adminApi.js';
import {
  ACTION_LABELS, MODE_LABELS, PROFILE_LABELS, SEGMENT_STATUS_LABELS, STATUS_LABELS, deviceLabel, segmentLabel, sessionStatusLabel,
  formatDateTime, formatScore, genuineLabel, shortId,
} from './format.js';
import Logo from '../brand/Logo';
import ThemeToggle from '../brand/ThemeToggle';
import { useTheme } from '../theme';
import './admin.css';

// Analist paneli (/admin): oturum listesi, filtreler ve segment segment karar ayrıntısı.
// Token tarayıcı sekmesi boyunca sessionStorage'da tutulur.
const TOKEN_KEY = 'neuralbank.adminToken';
const PAGE_SIZE = 50;
const NO_FILTERS = Object.freeze({ source: '', genuine: '', mode: '', action: '' });

// Simüle katılımcıların oturumları (participant.synthetic); gerçek veriyle karıştırılmasın diye rozetli
const SOURCE_LABELS = { REAL: 'Gerçek', SYNTHETIC: 'Sentetik' };
const SyntheticTag = () => <span className="tag tag-synthetic" title="Simüle kullanıcı (sentetik veri)">Sentetik</span>;
// Katılımcı onay ekranında renk görme güçlüğü bildirdi: oturumda Stroop yok, ağırlığı diğer testlere dağıldı
const StroopSkippedTag = () => <span className="tag tag-skipped" title="Renk görme güçlüğü bildirildi; Stroop gösterilmedi">Stroop atlandı</span>;

function readToken() {
  try {
    return window.sessionStorage.getItem(TOKEN_KEY) ?? '';
  } catch {
    return '';
  }
}

function storeToken(token) {
  try {
    if (token) window.sessionStorage.setItem(TOKEN_KEY, token);
    else window.sessionStorage.removeItem(TOKEN_KEY);
  } catch {
    // sessionStorage kapalıysa token yalnızca bellekte kalır
  }
}

function describeError(err) {
  if (err instanceof ApiError) {
    if (err.code === 'BANK_SESSION_NOT_FOUND') return 'Oturum bulunamadı.';
    return `Sunucu hatası (${err.status}): ${err.message}`;
  }
  return 'Sunucuya ulaşılamadı.';
}

// Seçili oturum adreste: /admin?session=<id>. Bağlantı yeni sekmede açılabilir, geri tuşu detayı kapatır.
const SESSION_PARAM = 'session';

function sessionHref(bankSessionId) {
  const url = new URL(window.location.href);
  if (bankSessionId) url.searchParams.set(SESSION_PARAM, bankSessionId);
  else url.searchParams.delete(SESSION_PARAM);
  return `${url.pathname}${url.search}${url.hash}`;
}

function sessionFromUrl() {
  return new URLSearchParams(window.location.search).get(SESSION_PARAM);
}

// PEAK: toplam risk daha önceki bir segmentin en yüksek değerinde tutuldu (neuralbank.risk.monotonic)
const REASON_TAGS = Object.freeze({
  FEATURE: () => 'Davranış',
  RULE: (r) => `Kural +${r.points}`,
  PEAK: (r) => `En yüksek ${r.riskScore}`,
  CRITICAL: (r) => `Kritik ${r.riskScore}`,
});

const DECISION_LABELS = Object.freeze({
  INSUFFICIENT_DATA: 'Veri yetersiz',
  NORMAL: 'Normal',
  HIGH_RISK: 'Yüksek risk',
  BLOCK: 'Engelle',
});

const LEVEL_LABELS = Object.freeze({
  NONE: '—', MILD: 'Hafif', MODERATE: 'Orta', SERIOUS: 'Ciddi', CRITICAL: 'Kritik',
});

const formatZ = (z) => (z == null ? '—' : z.toLocaleString('tr-TR', { maximumFractionDigits: 1, signDisplay: 'exceptZero' }));
const formatValue = (v) => (v == null ? '—' : v.toLocaleString('tr-TR', { maximumFractionDigits: Math.abs(v) >= 100 ? 0 : 2 }));

const isUnauthorized = (err) => err instanceof ApiError && err.status === 401;

function AdminApp() {
  const { theme, toggleTheme } = useTheme();
  const [token, setToken] = useState(readToken);
  const [tokenError, setTokenError] = useState(null);

  function logIn(value) {
    storeToken(value);
    setTokenError(null);
    setToken(value);
  }

  // 401: token yanlış ya da değişti; giriş formuna dönülür
  const rejectToken = useCallback(() => {
    storeToken('');
    setTokenError('Token geçersiz.');
    setToken('');
  }, []);

  return (
    <div className="admin-app">
      <header className="admin-header">
        <div className="admin-header-inner">
          <h1 className="admin-title">
            <Logo />
            <span className="admin-title-divider" aria-hidden="true" />
            <span className="admin-title-text">Analist paneli</span>
          </h1>
          <div className="admin-header-tools">
            <ThemeToggle theme={theme} onToggle={toggleTheme} />
            {token && <button type="button" className="btn btn-ghost btn-small" onClick={() => logIn('')}>Çıkış</button>}
          </div>
        </div>
      </header>
      <main className="admin-main">
        {token
          ? <Sessions key={token} token={token} onUnauthorized={rejectToken} />
          : <TokenForm error={tokenError} onSubmit={logIn} />}
      </main>
    </div>
  );
}

function TokenForm({ error, onSubmit }) {
  const [value, setValue] = useState('');
  return (
    <form className="admin-card admin-token" onSubmit={(e) => { e.preventDefault(); if (value.trim()) onSubmit(value.trim()); }}>
      <label htmlFor="admin-token">Analist token'ı</label>
      <input id="admin-token" type="password" className="text-input" autoComplete="off" value={value}
        onChange={(e) => setValue(e.target.value)} />
      {error && <p className="admin-error" role="alert">{error}</p>}
      <button type="submit" className="btn btn-primary">Giriş</button>
    </form>
  );
}

function Sessions({ token, onUnauthorized }) {
  const [filters, setFilters] = useState(NO_FILTERS);
  const [page, setPage] = useState({ items: [], nextBefore: null, loaded: false });
  const [config, setConfig] = useState(null);
  const [selected, setSelected] = useState(sessionFromUrl);
  const [error, setError] = useState(null);

  // Filtre değişince liste baştan yüklenir; yarışta eski cevap yazılmaz
  useEffect(() => {
    let current = true;
    adminApi.listSessions(token, { ...filters, limit: PAGE_SIZE })
      .then((result) => {
        if (!current) return;
        setPage({ ...result, loaded: true });
        setError(null);
      })
      .catch((err) => {
        if (!current) return;
        if (isUnauthorized(err)) onUnauthorized();
        else setError(describeError(err));
      });
    return () => { current = false; };
  }, [token, filters, onUnauthorized]);

  useEffect(() => {
    let current = true;
    adminApi.getRiskConfig(token)
      .then((result) => { if (current) setConfig(result); })
      .catch(() => { /* eşik özeti isteğe bağlı */ });
    return () => { current = false; };
  }, [token]);

  async function loadMore() {
    try {
      const result = await adminApi.listSessions(token, { ...filters, limit: PAGE_SIZE, before: page.nextBefore });
      setPage((p) => ({ items: [...p.items, ...result.items], nextBefore: result.nextBefore, loaded: true }));
    } catch (err) {
      if (isUnauthorized(err)) onUnauthorized();
      else setError(describeError(err));
    }
  }

  // Seçim adrese yazılır (geçmişe yeni kayıt); geri/ileri tuşu adresteki seçimi geri yükler
  const select = useCallback((id) => {
    if (sessionHref(id) !== `${window.location.pathname}${window.location.search}${window.location.hash}`) {
      window.history.pushState(null, '', sessionHref(id));
    }
    setSelected(id);
  }, []);

  useEffect(() => {
    const onPopState = () => setSelected(sessionFromUrl());
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  const setFilter = (name) => (e) => {
    select(null);
    setFilters((f) => ({ ...f, [name]: e.target.value }));
  };

  return (
    <>
      {config && (
        <p className="admin-config">
          Eşikler: şüpheli ≥ {config.risk.stepUpAt}, reddedildi ≥ {config.risk.blockAt}
          {' '}· davranış skoru eşiği {config.verificationThreshold} (segment riski 500)
        </p>
      )}
      <section className="admin-card">
        <div className="admin-filters">
          <Filter id="filter-source" label="Veri" value={filters.source} onChange={setFilter('source')}
            options={[['', 'Hepsi'], ...Object.entries(SOURCE_LABELS)]} />
          <Filter id="filter-genuine" label="Kişi" value={filters.genuine} onChange={setFilter('genuine')}
            options={[['', 'Hepsi'], ['true', 'Gerçek kullanıcı'], ['false', 'Saldırgan']]} />
          <Filter id="filter-mode" label="Mod" value={filters.mode} onChange={setFilter('mode')}
            options={[['', 'Hepsi'], ...Object.entries(MODE_LABELS)]} />
          <Filter id="filter-action" label="Karar" value={filters.action} onChange={setFilter('action')}
            options={[['', 'Hepsi'], ...Object.entries(ACTION_LABELS)]} />
        </div>
        {error && <p className="admin-error" role="alert">{error}</p>}
        <SessionTable items={page.items} loaded={page.loaded} selectedId={selected}
          onSelect={select} />
        {page.nextBefore && (
          <button type="button" className="btn-link admin-more" onClick={loadMore}>Daha fazla</button>
        )}
      </section>
      {selected && (
        <SessionDetail key={selected} token={token} bankSessionId={selected} listLoaded={page.loaded}
          onUnauthorized={onUnauthorized}
          onClose={() => select(null)} />
      )}
    </>
  );
}

function Filter({ id, label, value, onChange, options }) {
  return (
    <label className="admin-filter" htmlFor={id}>
      <span>{label}</span>
      <select id={id} value={value} onChange={onChange}>
        {options.map(([v, text]) => <option key={v} value={v}>{text}</option>)}
      </select>
    </label>
  );
}

function SessionTable({ items, loaded, selectedId, onSelect }) {
  if (!loaded) return <p className="admin-note">Yükleniyor…</p>;
  if (items.length === 0) return <p className="admin-note">Oturum yok.</p>;
  return (
    <div className="admin-table-wrap">
      <table className="admin-table" aria-label="Oturumlar">
        <thead>
          <tr>
            <th scope="col">Tarih</th><th scope="col">Hesap</th><th scope="col">Actor</th>
            <th scope="col">Kişi</th><th scope="col">Mod</th><th scope="col">Son risk</th>
            <th scope="col">Karar</th><th scope="col">Durum</th>
          </tr>
        </thead>
        <tbody>
          {items.map((s) => (
            <tr key={s.bankSessionId} className={s.bankSessionId === selectedId ? 'is-selected' : undefined}
              data-session={s.bankSessionId} onClick={() => onSelect(s.bankSessionId)}>
              <td>
                {/* Gerçek bağlantı: Ctrl/Cmd/orta tıkla yeni sekmede açılır; düz tıklama sayfada açar */}
                <a className="btn-link" href={sessionHref(s.bankSessionId)} onClick={(e) => {
                  e.stopPropagation();
                  if (e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
                  e.preventDefault();
                  onSelect(s.bankSessionId);
                }}>
                  {formatDateTime(s.startedAt)}
                </a>
              </td>
              <td title={s.account}><code>{shortId(s.account)}</code></td>
              <td title={s.actor}><code>{shortId(s.actor)}</code></td>
              <td>
                <span className="admin-tags">
                  <span className={s.genuine ? 'tag tag-genuine' : 'tag tag-attacker'}>{genuineLabel(s.genuine)}</span>
                  {s.synthetic && <SyntheticTag />}
                  {s.stroopSkipped && <StroopSkippedTag />}
                </span>
              </td>
              <td>{MODE_LABELS[s.mode] ?? s.mode}</td>
              <td className="num">{s.finalRisk ?? '—'}</td>
              <td>{s.finalAction ? <span className={`tag action-${s.finalAction}`}>{ACTION_LABELS[s.finalAction]}</span> : '—'}</td>
              <td>{sessionStatusLabel(s)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function SessionDetail({ token, bankSessionId, listLoaded, onUnauthorized, onClose }) {
  const [detail, setDetail] = useState(null);
  const [error, setError] = useState(null);
  const headingRef = useRef(null);

  // Detay uzun listenin altında açılır: görünür olsun diye oraya kaydırılır ve başlığa odaklanılır
  // (ekran okuyucu da yeni bölümü duyurur). Oturum değişince bileşen key ile yeniden kurulur.
  // Adresten açılışta liste sonradan yüklenip detayı aşağı iter: liste gelince bir kez daha kaydırılır.
  useEffect(() => {
    const heading = headingRef.current;
    heading?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
    heading?.focus({ preventScroll: true });
  }, [listLoaded]);

  useEffect(() => {
    let current = true;
    adminApi.getSession(token, bankSessionId)
      .then((result) => { if (current) setDetail(result); })
      .catch((err) => {
        if (!current) return;
        if (isUnauthorized(err)) onUnauthorized();
        else setError(describeError(err));
      });
    return () => { current = false; };
  }, [token, bankSessionId, onUnauthorized]);

  return (
    <section className="admin-card admin-detail" aria-label="Oturum detayı">
      <div className="admin-detail-head">
        <h2 ref={headingRef} tabIndex={-1}>Oturum <code>{shortId(bankSessionId)}</code></h2>
        <button type="button" className="btn-link" onClick={onClose}>Kapat</button>
      </div>
      {error && <p className="admin-error" role="alert">{error}</p>}
      {!detail && !error && <p className="admin-note">Yükleniyor…</p>}
      {detail && <DetailBody detail={detail} />}
    </section>
  );
}

// Segment özeti değeri: ms ve px/sn tam sayı, "%" (100 karakterde) ve oranlar Türkçe ondalıkla; diğer birimler
// (px, ms/bit) sayının arkasında
function formatMetric({ value, unit }) {
  if (unit === 'ms' || unit === 'px/sn') return `${Math.round(value).toLocaleString('tr-TR')} ${unit}`;
  const text = value.toLocaleString('tr-TR', { maximumFractionDigits: unit === '%' ? 1 : 2 });
  if (unit === '%') return `%${text}`;
  return unit ? `${text} ${unit}` : text;
}

// Bu segmentin nedenleri: önceki segmentlerden taşınan özellik ve kural nedenleri yalnızca kendi segmentlerinde
// gösterilir (PEAK, toplamın hangi segmentte tutulduğunu söyler; kalır)
function ownReasons(g) {
  return g.reasons.filter((r) => r.kind === 'PEAK' || r.kind === 'CRITICAL' || !r.segments
    || r.segments.includes(g.segment));
}

// Kritik anomali katmanı (risk_assessment.critical): sayılar, kurallar, harf çiftleri, hata profili, gölge karar
function CriticalPanel({ segment: g }) {
  const c = g.critical;
  const label = segmentLabel(g.segment);
  return (
    <div className="admin-critical" data-critical={g.sessionId}>
      <h3>{label}: kritik anomali {c.enforced ? '(uygulandı)' : '(gölge mod)'}</h3>
      <p className="admin-note">
        Hesap: robust z = (değer − profil <strong>medyanı</strong>) / (1,4826 × medyan mutlak sapma, tabanlı).
        Yalnızca güvenilir ölçümler (harf çiftinde oturumda en az 5 örnek); tabloda en çok sapan 5 çift. Aşağıdaki
        &quot;nedenler&quot; Scaled Manhattan'dır (profil <strong>ortalaması</strong>, ortalama mutlak sapma), bu yüzden değerler
        ve sıralama farklı olabilir.
      </p>
      <dl className="admin-facts">
        <dt>Oturum kararı</dt><dd><strong>{DECISION_LABELS[c.decision] ?? c.decision}</strong></dd>
        <dt>{c.enforced ? 'Uygulanan risk' : 'Gölge mod açık olsaydı'}</dt>
        <dd className="num">{c.wouldBeRisk} · {ACTION_LABELS[c.wouldBeAction] ?? c.wouldBeAction}</dd>
        <dt>Normal hesap</dt><dd className="num">{c.computedRisk}</dd>
        <dt>Bağımsız uyumsuzluk</dt>
        <dd className="num">kritik {c.counts.critical} · ciddi {c.counts.serious} · orta {c.counts.moderate}</dd>
        <dt>Fare (ayrı)</dt>
        <dd className="num">kritik {c.mouseCounts.critical} · ciddi {c.mouseCounts.serious} · orta {c.mouseCounts.moderate}</dd>
        {!c.sufficient && (<><dt>Bu segment</dt><dd>{c.insufficientReason}</dd></>)}
      </dl>
      {c.rulesFired.length > 0 && (
        <ul className="admin-critical-rules">
          {c.rulesFired.map((r) => (
            <li key={r.rule}><span className="tag">{DECISION_LABELS[r.decision]}</span> {r.text}</li>
          ))}
        </ul>
      )}
      {c.pairs?.length > 0 && (
        <div className="admin-table-wrap">
          <table className="admin-table" aria-label={`${label}: en çok sapan harf çiftleri`}>
            <thead>
              <tr>
                <th scope="col">Harf çifti</th><th scope="col">Profil medyanı basma→basma</th><th scope="col">Şimdi</th>
                <th scope="col">Profil medyanı bırakma→basma</th><th scope="col">Şimdi</th>
                <th scope="col">Örnek (oturum / profil)</th><th scope="col">|z|</th><th scope="col">Seviye</th>
              </tr>
            </thead>
            <tbody>
              {c.pairs.map((p) => (
                <tr key={p.pair}>
                  <th scope="row">{p.pair}</th>
                  <td className="num">{formatValue(p.profileDdMs)} ms</td><td className="num">{formatValue(p.currentDdMs)} ms</td>
                  <td className="num">{formatValue(p.profileUdMs)} ms</td><td className="num">{formatValue(p.currentUdMs)} ms</td>
                  <td className="num">{p.sessionSamples ?? '—'} / {p.profileSamples ?? '—'}</td>
                  <td className="num">{formatValue(p.maxAbsZ)}</td><td>{LEVEL_LABELS[p.level]}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {c.errorProfile?.length > 0 && (
        <div className="admin-table-wrap">
          <table className="admin-table" aria-label={`${label}: hata profili`}>
            <thead>
              <tr>
                <th scope="col">Hata özelliği</th><th scope="col">Profil medyanı</th><th scope="col">Şimdi</th>
                <th scope="col">z</th><th scope="col">Seviye</th>
              </tr>
            </thead>
            <tbody>
              {c.errorProfile.map((f) => (
                <tr key={f.feature}>
                  <th scope="row"><code>{f.feature}</code></th>
                  <td className="num">{formatValue(f.profileMedian)}</td><td className="num">{formatValue(f.value)}</td>
                  <td className="num">{formatZ(f.z)}</td><td>{f.level ? LEVEL_LABELS[f.level] : 'ölçülmedi'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {c.anomalies.length > 0 && (
        <ul className="admin-critical-anomalies">
          {c.anomalies.slice(0, 8).map((a) => (
            <li key={a.feature}>
              <code>{a.feature}</code>: {formatValue(a.value)}, profil medyanı {formatValue(a.profileMedian)} (z {formatZ(a.z)},
              {' '}{LEVEL_LABELS[a.level]}{a.oneOff ? ', tek gecikmeye duyarlı: üst sınırlı' : ''})
            </li>
          ))}
        </ul>
      )}
      <p className="admin-note">{c.explanation}</p>
    </div>
  );
}

function DetailBody({ detail }) {
  const { session: s, segments } = detail;
  const lastCritical = segments.filter((g) => g.critical).at(-1)?.critical;
  return (
    <>
      <dl className="admin-facts">
        <dt>Başlangıç</dt><dd>{formatDateTime(s.startedAt)}</dd>
        <dt>Hesap</dt><dd><code>{s.account}</code></dd>
        <dt>Actor</dt><dd><code>{s.actor}</code></dd>
        <dt>Kişi</dt><dd>{genuineLabel(s.genuine)}</dd>
        <dt>Veri</dt><dd>{s.synthetic ? <SyntheticTag /> : 'Gerçek katılımcı'}</dd>
        <dt>Mod</dt><dd>{MODE_LABELS[s.mode] ?? s.mode}</dd>
        <dt>Cihaz</dt><dd>{deviceLabel(s)}</dd>
        <dt>Stroop</dt><dd>{s.stroopSkipped ? 'Atlandı (renk görme güçlüğü bildirildi)' : 'Atlanmadı'}</dd>
        <dt>Durum</dt><dd>{sessionStatusLabel(s)}{sessionStatusLabel(s) !== (STATUS_LABELS[s.status] ?? s.status) ? ` (sunucuda: ${STATUS_LABELS[s.status] ?? s.status})` : ''}{s.transferStatus ? ` · eski transfer: ${s.transferStatus}` : ''}{s.stepUpPassed ? ' · SMS doğrulandı' : ''}</dd>
        <dt>Son risk</dt><dd>{s.finalRisk ?? '—'}{s.finalAction ? ` · ${ACTION_LABELS[s.finalAction]}` : ''}</dd>
        {lastCritical && (
          <>
            <dt>Kritik katman</dt>
            <dd className="admin-final-critical">
              {DECISION_LABELS[lastCritical.decision]} · {lastCritical.enforced ? 'uygulandı' : 'gölge mod'} · {lastCritical.explanation}
            </dd>
          </>
        )}
      </dl>
      {segments.length === 0
        ? <p className="admin-note">Segment yok.</p>
        : (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="Segmentler">
              <thead>
                <tr>
                  <th scope="col">Segment</th><th scope="col">Durum</th><th scope="col">Profil</th>
                  <th scope="col">Davranış skoru</th><th scope="col">Segment riski</th><th scope="col">Kural puanı</th>
                  <th scope="col">Toplam risk</th><th scope="col">Aksiyon</th><th scope="col">Olay</th>
                </tr>
              </thead>
              <tbody>
                {segments.map((g) => (
                  <tr key={g.sessionId}>
                    <th scope="row">{segmentLabel(g.segment)}</th>
                    <td>{SEGMENT_STATUS_LABELS[g.status] ?? g.status}</td>
                    <td>{PROFILE_LABELS[g.profileStatus] ?? '—'}</td>
                    <td className="num">{formatScore(g.behaviorScore)}</td>
                    <td className="num">{g.segmentRisk ?? '—'}</td>
                    <td className="num">{g.rulePoints == null ? '—' : `+${g.rulePoints}`}</td>
                    <td className="num"><strong>{g.riskScore ?? '—'}</strong></td>
                    <td>{g.action ? ACTION_LABELS[g.action] : '—'}</td>
                    <td className="num">{g.eventCount}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      {segments.filter((g) => g.summary?.length > 0).map((g) => (
        <div key={`${g.sessionId}-summary`} className="admin-summary">
          <h3>{segmentLabel(g.segment)}: özet</h3>
          <dl className="admin-facts">
            {g.summary.map((m) => (
              <div key={m.label} className="admin-fact">
                <dt>{m.label}</dt><dd className="num">{formatMetric(m)}</dd>
              </div>
            ))}
          </dl>
        </div>
      ))}
      {segments.filter((g) => g.critical).map((g) => <CriticalPanel key={`${g.sessionId}-critical`} segment={g} />)}
      {segments.map((g) => (
        <div key={g.sessionId} className="admin-reasons">
          <h3>{segmentLabel(g.segment)}: nedenler</h3>
          <p className="admin-note">Scaled Manhattan: profil ortalamasından uzaklık, ortalama mutlak sapma (MAD) cinsinden; segment skoru buradan.</p>
          {ownReasons(g).length > 0
            ? (
              <ul>
                {ownReasons(g).map((r) => (
                  <li key={`${r.kind}-${r.segments?.join() ?? ''}-${r.feature ?? r.rule ?? ''}`}>
                    <span className={`tag reason-${r.kind}`}>{REASON_TAGS[r.kind]?.(r) ?? r.kind}</span> {r.text}
                  </li>
                ))}
              </ul>
            )
            : <p className="admin-note">{g.action ? 'Belirgin bir sapma ya da kural yok.' : 'Karar yok.'}</p>}
        </div>
      ))}
    </>
  );
}

export default AdminApp;
