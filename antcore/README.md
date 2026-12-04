# Clinic WhatsApp AI Bot (Java 8)

Multi-tenant WhatsApp RAG bot for clinics with:

- Meta WhatsApp Cloud API (talk to customers)
- Lead conversion + funnel tracking (EN / Bahasa Malaysia)
- Social auto-poster (Facebook / Instagram → WhatsApp CTA)
- Clinic subscriptions + Stripe checkout (Billplz hook later)
- Cheap RAG in Postgres (no paid search required for v1)

**Not related to any bank system.**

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
| Billing | Stripe Checkout subscriptions | $0 + Stripe % of clinic payments |
| Domain / HTTPS | Cloudflare free + Railway URL | $0–10 |

**How we stay near $50**

1. QA cache (similar question → no LLM tokens)
2. `gpt-4o-mini` only
3. No Azure AI Search / Redis until you have many clinics
4. Mocks ON locally = **$0**
5. Aggressive short WhatsApp answers

When revenue grows, move knowledge to Azure AI Search free/basic and optionally Azure OpenAI.

---

## Quick start (local, free)

```bash
cd clinic-whatsapp-bot
mvn spring-boot:run
```

Defaults: H2 DB, all mocks ON (`APP_MOCK_*=true`).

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

### Clinic pays you (subscription checkout)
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
| POST | `/api/tenants` | Create clinic account |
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
  → INTEREST (asked treatment/price)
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
