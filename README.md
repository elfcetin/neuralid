# NeuralID

Behavioral identity verification from keyboard and mouse dynamics. Senior design project (CMPE 492), Department of Computer Engineering, TED University.

A correct password shows that someone knows the password, not that they own the account. NeuralID adds a second question: does the person at the keyboard behave like the account owner? Participants log in and complete six short tests. The system measures key hold times, transitions between keys, typing errors and mouse movement, builds a personal profile from the first five sessions, and compares every later session with it. Each session gets a risk score from 0 to 1000, a decision (allow, step up or block) and readable reasons.

**Live system:** https://neuralid.onrender.com · participate: [/test](https://neuralid.onrender.com/test) · demo: [/test?demo=1](https://neuralid.onrender.com/test?demo=1)

**Team:** Zümra Gönder, Elif Çetin, Onur Kaya, İlhan Yusuf Güneş · **Supervisor:** Mehmet Evren Coşkun

> This is a research prototype. The thresholds are initial values and have not been calibrated on enough real participants. Do not use it to protect real accounts.

## Features

- **Test battery.** Login, then paragraph typing, digit code entry, target clicking, slider, line tracing and a Stroop task (about 4–7 minutes). Participants with color vision deficiency can skip Stroop.
- **Turkish and English.** The site and tests are available in both languages. The content language is tied to the account, so profiles never mix languages. The keyboard model works on physical key positions (Turkish Q, US, Dvorak).
- **Collection and demo modes.** In collection mode the decision is only stored. In demo mode (`?demo=1`) the participant sees the risk and the result of each test.
- **Analyst panel** (`/admin`, token required). Session list with filters, segment scores, critical anomalies and the reason for every decision.
- **Public statistics.** Aggregate data only; groups with fewer than five people are hidden; simulated data is labeled.
- **Privacy.** Username and password fields send only key categories and timing, never characters. Passwords are stored as BCrypt hashes. No name or email is collected.

## How verification works

1. **Profile.** The first five collection sessions of the account owner build a profile per test: the mean and mean absolute deviation of each feature.
2. **Segment score.** A hardened Scaled Manhattan detector compares each new segment with the profile. Deviation floors and a cap per feature keep a five-session profile stable. The paragraph test weights feature groups: letter transitions 0.45, errors and corrections 0.25, hold times 0.10, rhythm 0.10, pauses 0.10. Letter pairs are measured by direction (for example a→r and r→a separately), and errors by aligning the typed text with the target text.
3. **Risk.** Segment scores are combined with weights and population rules (bot typing, bot mouse, pasted password, paste in a test, password hesitation). The total risk never decreases within a session.
4. **Critical anomaly layer.** Looks for several independent extreme deviations (robust z-score, median and 1.4826 × median absolute deviation) that an average would hide. For example, two independent critical deviations raise the risk to at least 900 (block). Related measurements count once; mouse tests alone can never block. Controlled by `NEURALBANK_RISK_CRITICAL_ENFORCE` (enforced on the live site, observe-only by default in development).

| Total risk | Decision |
| --- | --- |
| 0–499 | Allow |
| 500–799 | Step up |
| 800–1000 | Block |

Raw events are kept, so all stored sessions can be recalculated when the algorithm changes (`reprocess` command, see `docs/PLAN.md`).

## Repository structure

| Folder | Content |
| --- | --- |
| `backend/` | Spring Boot (Java 21) API, Flyway migrations (V1–V15), feature extraction, verification, risk engine, reprocess command |
| `frontend/` | React + Vite: public site (`/`), participant app (`/test`), analyst panel (`/admin`) |
| `analysis/` | Python: simulated participant generator, evaluation (FAR, FRR, EER, ROC-AUC), algorithm v2 reports (`analysis/algo_v2/`), CMU benchmark |
| `docs/` | `PLAN.md` (design decisions, test design, deployment and release steps), `API.md` |

## Running locally

Requirements: Java 21, Node.js 22, Docker; Python 3 for the analysis tools.

```bash
git clone https://github.com/elfcetin/neuralid
cd neuralid
cp .env.example .env              # set a local password and an admin token
docker compose up -d              # local PostgreSQL
cd backend && ./mvnw spring-boot:run
```

In a second terminal:

```bash
cd frontend
npm ci
npm run dev                       # http://localhost:5173
```

The backend log shows which database it uses: `Veritabanı: yerel` (local) or `Veritabanı: ORTAK` (shared).

**Shared database.** The team and the live site share a Neon PostgreSQL database, configured with `DB_URL`, `DB_USER` and `DB_PASSWORD` in `.env`. Credentials are shared privately and are never committed. A safeguard stops the backend from applying a new migration to the shared database unless `NEURALID_ALLOW_SHARED_DB_MIGRATION=true` is set; only the deployment sets it. Use the local database while working on a branch that adds a migration.

## Tests

```bash
cd backend && ./mvnw test                      # needs the local Docker database
cd frontend && npm test && npm run lint
cd analysis && pip install -r requirements.txt && python -m pytest
```

Backend tests always use a separate local test database and refuse to run against the shared one.

## Deployment

A single service: the root `Dockerfile` builds the frontend into the Spring Boot application, and Render runs the image with `render.yaml` (Frankfurt, free plan; the first request after 15 idle minutes takes about a minute). The live site is deployed from `feature/cognitive-battery`, the default branch, through the deployment fork [mooringaa/neuralid](https://github.com/mooringaa/neuralid). Environment variables, backups, the release checklist and the rollback path are described in `docs/PLAN.md`.

## Status

The system is complete from data capture to explained decision and is live. A first pilot on four real accounts flagged all 19 impostor sessions, but two of four owner sessions were asked for step-up verification. This sample is far too small for an accuracy claim. Simulated data is used only to compare settings, never as evidence of accuracy. Next steps: more real sessions per person, error rates per test, and calibration of thresholds, weights and the critical layer.

## Data protection

Participants give consent before their first session and receive a pseudonymous code (`NID-XXXXX`). To have their data deleted, they give this code to a team member. Database dumps and exported data must never be committed or shared outside the team.
