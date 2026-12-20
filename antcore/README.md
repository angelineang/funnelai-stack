# AntcoreAI — Java API (Java 8)

**The AI that grows together with your business.**

AntcoreAI is a multi-industry, multi-tenant AI customer-engagement platform for
businesses in Kuala Lumpur, Selangor and across Malaysia — not only clinics.
One private memory per business answers WhatsApp and Messenger, books the next
visit, updates the CRM, and keeps social posts moving, in English, Bahasa
Malaysia and 中文, while the team can take over any chat. Replies read the
customer's mood and answer in that tone.

Industry templates: Healthcare / Dental, F&B / Restaurant, E-commerce,
Beauty & Wellness, Education / Tuition, Real Estate, Automotive,
Professional Services, Law / Legal, Technology, Advertising / Marketing,
and Other. Healthcare and beauty & wellness are one vertical (and the loaded
demo), not the whole product.

This `antcore/` service is the Java backend. The React portal lives in
`../funnelai/`; see the repo root README for the GitHub Actions deployment to
Alibaba Cloud ECS.

- Meta WhatsApp Cloud API + Messenger (talk to customers)
- Lead conversion + funnel tracking (EN / Bahasa Malaysia / 中文)
- Social auto-poster (Facebook / Instagram → WhatsApp CTA)
- Business subscriptions + Stripe checkout (Billplz hook later)
- RAG in Postgres/pgvector from each business's own uploaded knowledge

## Bot intelligence

- **Confidence gating** — every RAG answer gets a 0–1 confidence score from
  retrieval evidence (cosine, margin, BM25, cache). Below
  `app.intelligence.clarify-threshold` (default 0.35) the bot asks a clarifying
  question; below `handover-threshold` (default 0.18) it does not guess — it
  hands over to staff with a summary. Disable with
  `app.intelligence.confidence-gating-enabled=false`.
- **Customer memory** — per tenant + customer facts (name, interest, preferred
  day/time, language, last booking) are remembered across conversations and
  injected as context. Never shared across tenants.
  `GET /api/bot/{tenantCode}/memory?waUser=...`
- **Learn from corrections** — staff replies and unanswered/low-confidence
  questions become clustered, owner-reviewable knowledge suggestions.
  `GET /api/bot/{tenantCode}/suggestions`,
  `POST .../suggestions/{id}/approve|reject` (approve ingests into knowledge).
- **Guarded actions** — Antcore is not integrated with the business's real
  booking system, so availability is never promised and bookings are never
  auto-confirmed. The bot collects the preferred day/time, asks the customer
  to confirm that preference (YES/NO; proposal expires after
  `app.intelligence.pending-action-ttl-minutes`, default 30), then creates a
  booking **request** (`SENT_TO_RECEPTIONIST`, lead `BOOKING_REQUESTED`,
  funnel BOOKING stage). The team confirms/rejects through the existing
  staff flow; only then is the customer told it is confirmed.
- **Eval set** — seed cases for all 12 industry templates in EN/BM/中文
  (unknown-price safety cases must not invent a number).
  `POST /api/bot/{tenantCode}/eval/run` with optional `{"maxCases": 9}`
  returns accuracy, handover rate, and average confidence. Run it after
  model/prompt/knowledge changes; each case costs model tokens.

New tables (`customer_memory`, `knowledge_suggestion`, `pending_action`) are
created by Hibernate `ddl-auto: update` on deploy.

---

## ~USD 50 / month stack (free + low-cost)

| Piece | Choice | Est. cost |
|---|---|---|
| Hosting | Railway / Render / Fly.io (1 small instance) | $5–15 |
| Database | Neon or Supabase Postgres **free tier** | $0 |
| AI chat + embed | OpenAI `gpt-4o-mini` + `text-embedding-3-small` | $10–25 |
| Vector search | **Postgres in-app cosine** (v1) — skip Azure AI Search | $0 |
| Redis | Skip | $0 |
| WhatsApp | Meta Cloud API | Meta conversation fees (usage) |
| Social posts | Meta Graph API (Page + IG) | $0 API |
| Billing | Stripe Checkout subscriptions | $0 + Stripe % of subscription payments |
| Domain / HTTPS | Cloudflare free + Railway URL | $0–10 |

**How we stay near $50**

1. QA cache (similar question → no LLM tokens)
2. `gpt-4o-mini` only
3. No Azure AI Search / Redis until you have many businesses
4. Mocks ON locally = **$0**
5. Aggressive short WhatsApp answers

When revenue grows, move knowledge to Azure AI Search free/basic. Chat stays on ChatGPT.

---

## Quick start (local, free)

```bash
cd antcore
mvn spring-boot:run
```

Defaults: H2 DB, all mocks ON (`APP_MOCK_*=true`).

The examples below use the `demo-clinic` tenant — the beauty & wellness demo. Any industry tenant works the same way.

### Demo ask
```bash
curl -X POST http://localhost:8080/api/ask -H "Content-Type: application/json" -d "{\"tenantCode\":\"demo-clinic\",\"question\":\"Does Hydrafacial hurt?\",\"waUser\":\"60110001111\"}"
```

### Demo WhatsApp pipeline
```bash
curl -X POST http://localhost:8080/api/demo/whatsapp -H "Content-Type: application/json" -d "{\"to\":\"60123456789\",\"from\":\"60110001111\",\"text\":\"Berapa harga Hydrafacial? Nak tempah\"}"
```

### Schedule social post (EN or BM)
```bash
curl -X POST http://localhost:8080/api/social/schedule -H "Content-Type: application/json" -d "{\"tenantCode\":\"demo-clinic\",\"platform\":\"FACEBOOK\",\"locale\":\"ms\",\"caption\":\"Promo Hydrafacial minggu ini!\",\"campaign\":\"hydra-march\"}"
```

### Funnel summary (BM labels)
```bash
curl "http://localhost:8080/api/funnel/demo-clinic/summary?locale=ms"
```

### Business pays you (subscription checkout)
```bash
curl -X POST http://localhost:8080/api/billing/checkout -H "Content-Type: application/json" -d "{\"tenantCode\":\"demo-clinic\",\"plan\":\"STARTER\"}"
```

---

## Main APIs

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/webhooks/meta/whatsapp` | Meta webhook verify + inbound WhatsApp and Facebook Messenger. The same handlers are on `/webhooks/meta/messenger`. |
| POST | `/api/demo/whatsapp` | Local WhatsApp simulation |
| POST | `/api/ask` | RAG ask |
| POST | `/api/ingest` | Add knowledge chunk |
| POST | `/api/tenants` | Create business (tenant) account |
| POST | `/api/billing/checkout` | Stripe/mock subscription pay |
| POST | `/api/social/schedule` | Auto-poster schedule |
| POST | `/api/social/{id}/publish` | Publish now |
| GET | `/api/funnel/{code}/summary` | Funnel counts EN/BM |
| POST | `/api/funnel/{code}/convert` | Mark lead converted |

---

## Funnel (basic)

```text
AWARE (saw FB/IG post)
  → ENGAGE (started WhatsApp)
  → INTEREST (asked about a product, service or price)
  → BOOKING (requested slot)
  → CONVERTED (real customer)
```

Labels available in **English** and **Bahasa Malaysia** (`messages_en.properties` / `messages_ms.properties`).

---

## Go live checklist (still cheap)

1. Create Meta App → WhatsApp and Messenger → set the callback to `https://YOUR_HOST/webhooks/meta/whatsapp` (verify token `META_VERIFY_TOKEN`). Messenger replies use the page token saved when that company connects Facebook.
2. Set `APP_MOCK_META=false`, fill `META_*`
3. Set `OPENAI_API_KEY`, `APP_MOCK_AI=false`
4. Neon Postgres URL → `SPRING_PROFILES_ACTIVE=prod`
5. Stripe products/prices → `APP_MOCK_PAYMENT=false`
6. Facebook Page token for auto-poster → `APP_MOCK_SOCIAL=false`
7. Deploy JAR to Railway/Render

---

## Project layout

```text
com.clinicbot
  controller/   Meta, Ask, Billing, Social, Funnel, Tenant
  service/      RAG, WhatsApp, Social, Billing, Lead, Funnel, i18n
  domain/       Tenant, Lead, SocialPost, FunnelEvent, KnowledgeChunk, QaCache...
  repository/
  config/
```

Java **8** + Spring Boot **2.7.18**.
