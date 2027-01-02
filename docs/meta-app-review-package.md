# AntcoreAI — Meta App Review Package

Prepared 22 December 2026. App: **antcoreAI** (App ID 2037109590309811), Published, business portfolio Antcore.ai.
Goal: Advanced Access so any subscribing business can connect its own Facebook Page / Instagram account **without** being added as an app role.

> ⚠️ Placeholders only Angeline can fill are marked **[FILL: ...]**. Do not submit until every [FILL] is replaced. Never paste app secret, access tokens, or test-account passwords into chat — credentials go only into Meta's console fields.

---

## 0. Submission checklist (in order)

1. ☐ Fill placeholders in §1 (legal entity, contact email, category) and on https://antcore.ai/privacy (legal entity name).
2. ☐ App Settings → Basic: complete every field in §1. Save.
3. ☐ Facebook Login for Business → Settings: add redirect URIs (§7). Create configuration (§7), copy Configuration ID into ECS `/opt/funnelai/.env` as `META_FACEBOOK_LOGIN_CONFIG_ID=` (and `META_INSTAGRAM_LOGIN_CONFIG_ID=` if separate), restart/redeploy. Configuration must include `public_profile`.
4. ☐ Create reviewer test assets (§5): test business account in AntcoreAI portal + test Facebook Page (+ Instagram professional account linked to it) that the reviewer can connect. Record screencast (§6).
5. ☐ App Review → Permissions and Features: request Advanced Access for each permission in §3 (one justification text each, copy-paste).
6. ☐ App Review submission form: App settings ✓ (auto), Allowed usage (§4.1), Data handling (§4.2), Reviewer instructions (§5), upload screencast.
7. ☐ Business Verification for Antcore.ai portfolio if prompted (also relevant to WhatsApp account lock): Business Settings → Business info → verify legal name/address/website https://antcore.ai match documents.
8. ☐ Submit. Reply to reviewer questions within the console; typical review takes days to a few weeks. If rejected, fix exactly what the rejection names and resubmit — do not argue generically.
9. ☐ After approval: test Connect with a non-role personal profile, confirm Page picker + Connected, then announce to customers.

**Interim rule until approval:** only app-role profiles (Angeline Ang, whatsapp-api) can connect. Customers cannot self-connect Facebook/Instagram yet. WhatsApp onboarding is a separate Meta flow.

---

## 1. App Settings → Basic (copy-paste values)

| Field | Value |
|---|---|
| App name | antcoreAI |
| App contact email | **[FILL: monitored email, e.g. admin@antcore.ai]** |
| Privacy policy URL | https://antcore.ai/privacy |
| Terms of service URL | https://antcore.ai/terms |
| User data deletion | Data deletion instructions URL: https://antcore.ai/data-deletion |
| Category | Business and Pages **[confirm closest available category]** |
| App icon | Antcore gold ant mark, 1024×1024 PNG **[FILL: upload]** |
| Business portfolio | Antcore.ai (already claimed) |
| App domains | antcore.ai |
| Website URL | https://antcore.ai |

App description (if asked):
> AntcoreAI is a multi-tenant AI customer-engagement platform for businesses in Malaysia. A business connects its own Facebook Page, Instagram professional account and WhatsApp number. Our AI assistant answers that business's customers on Messenger, Instagram and WhatsApp using only that business's own knowledge, captures booking requests for the business team to confirm, updates its CRM, replies to Page/Instagram comments as configured, and publishes social posts the business schedules. Each business's data is fully isolated from other businesses.

---

## 2. What the app does (use in Allowed usage / reviewer intro)

> AntcoreAI serves Malaysian businesses (healthcare, F&B, beauty, education, real estate, automotive, professional services and others). The business owner signs in to our portal, clicks Connect Facebook or Connect Instagram, authorizes through Facebook Login for Business, selects their business portfolio and Page/Instagram account, and confirms in our Page picker. After connection: (1) customer Messenger/Instagram messages appear in the business's AntcoreAI inbox and are answered by an AI assistant grounded in that business's uploaded knowledge, with human handover; (2) booking requests are collected as pending and only confirmed by the business team; (3) the business can schedule/publish Page and Instagram posts and auto-reply to comments; (4) aggregated Page/ad insights are shown in the business's analytics. The business can disconnect at any time, which deletes its tokens.

---

## 3. Permissions — justification copy-paste (one per permission)

Audit note (22 Dec 2026): every permission below is requested in `ChannelConnectService` and used by a live feature; none trimmed. `groups_access_member_info` is only requested in the separate Facebook Groups connect flow — **recommendation: submit it in a later, separate review** if Groups posting is not a launch feature, so it cannot delay the core Page/Instagram approval.

> Lead Ads note (22 Dec 2026): `leads_retrieval` + `pages_manage_ads` are requested in the Facebook connect scope so Lead Ads testing works under Standard Access for app-role users / Page admins. They are **not** part of this core submission — do not add them to it. Advanced Access for customer Pages goes in the separate ads submission (with Lead Access assignment per Page). If a Login for Business configuration is used, add both permissions to that configuration for testing.
> Insights note (22 Dec 2026): `read_insights` (Facebook Page insights) + `instagram_manage_insights` (IG insights) are requested on connect for Funnel Builder stage metrics, testing under Standard Access for app-role users / Page admins. They are **not** part of this core submission — Advanced Access for customer Pages/accounts goes in the separate ads submission. If a Login for Business configuration is used, add both permissions to that configuration for testing.

### public_profile
- **Why:** Identify the person connecting so we can show who authorized the connection and bind it to the correct AntcoreAI business account.
- **How used:** Read app-scoped user ID and name after login; stored with the channel connection record. No profile data is shown publicly or shared with other tenants.
- **User benefit:** The business owner can verify they connected with the correct personal admin profile.
- **Example flow:** Owner clicks Connect Facebook → Meta dialog → returns to AntcoreAI → picker shows their Pages → connection saved under their business.

### pages_show_list
- **Why:** List the Pages the owner admins so they can choose which Page to connect.
- **How used:** `GET /me/accounts` (id, name, linked Instagram account) to render our Page picker. Only the Page the owner selects is connected; other Pages' data is not stored.
- **User benefit:** Businesses managing several Pages connect the right one; prevents silent wrong-Page connection.

### pages_read_engagement
- **Why:** Read Page posts/comments and Page insights for the connected Page.
- **How used:** Pull Page feed/comments into the business's social inbox and aggregated insights (reach, engagements) into its analytics dashboard.
- **User benefit:** Owner sees customer comments and performance in one place with their CRM.

### pages_read_user_content
- **Why:** Required dependency to read user comments on Page posts so the assistant can reply to them.
- **How used:** Read comment text/author name on the connected Page's posts; shown only to that business's staff.
- **User benefit:** Customer questions in comments get answered instead of missed.

### pages_manage_engagement
- **Why:** Post replies to comments on the connected Page.
- **How used:** When the business enables comment auto-reply (or staff approves a reply), we POST the reply to that comment. Replies are grounded in the business's knowledge; low-confidence cases hand over to staff.
- **User benefit:** Faster, consistent comment responses in English/Bahasa Malaysia/Chinese.

### pages_manage_posts
- **Why:** Publish and schedule posts to the connected Page.
- **How used:** Social Publisher and auto-post: the business writes/approves content and time; we publish via `/{page-id}/feed` at that time (Asia/Kuala_Lumpur). Nothing is posted without the business configuring it.
- **User benefit:** Businesses keep their Page active without manual daily posting.

### pages_messaging
- **Why:** Receive and reply to Messenger messages sent to the connected Page — the core of our product.
- **How used:** Webhooks deliver customer messages to the business's isolated inbox; AI replies from that business's knowledge; staff can take over any conversation. Booking requests collected as pending for team confirmation.
- **User benefit:** Customers get instant answers 24/7; staff handle only cases needing a human.

### pages_manage_metadata
- **Why:** Subscribe the connected Page to Messenger webhooks and manage Page metadata needed for messaging.
- **How used:** `/{page-id}/subscribed_apps` on connect so messages/comments reach the correct tenant; unsubscribed on disconnect.
- **User benefit:** Messages reliably arrive in the right business's inbox.

### business_management
- **Why:** Access the business portfolio assets (Pages, Instagram accounts, ad accounts) the owner selects in Facebook Login for Business.
- **How used:** Resolve which Page/IG/ad account belongs to the selected portfolio and store those asset IDs for the tenant. We do not modify business settings or people.
- **User benefit:** Owners with Business Manager setups connect the correct assets in one flow.

### ads_read
- **Why:** Show aggregated ad performance for the connected business.
- **How used:** Read ad account id/name and aggregated insights (reach, impressions, clicks, CTR, spend, last 30 days) into the business's analytics. Read-only; we never create or modify ads.
- **User benefit:** Owner sees whether ads drive chats/bookings, next to funnel data.
- **Note:** If Meta pushes back, this is the first permission that can be dropped without breaking connect/messaging.

### instagram_basic
- **Why:** Identify the Instagram professional account linked to the selected Page.
- **How used:** Read IG account ID, username, name; shown in picker and dashboard as the connected account.
- **User benefit:** Owner confirms the correct IG account is connected.

### instagram_content_publish
- **Why:** Publish/schedule Instagram posts the business creates.
- **How used:** Create media container and publish via `/{ig-id}/media` + `media_publish` at the business's scheduled time. Nothing posts without business configuration.
- **User benefit:** Same scheduled content reaches Instagram without manual reposting.

### instagram_manage_comments
- **Why:** Read and reply to comments on the business's Instagram media.
- **How used:** Comments appear in the social inbox; replies posted only as configured/approved by the business.
- **User benefit:** IG customer questions answered in one inbox.

### instagram_manage_messages
- **Why:** Receive and reply to Instagram direct messages — core product, same as Messenger.
- **How used:** Webhook messages into the tenant inbox; AI reply from business knowledge; human handover; booking requests pending team confirmation.
- **User benefit:** Instant DM answers, staff handle exceptions.

### groups_access_member_info (separate flow — defer if possible)
- **Why:** Only in the optional Facebook Groups connect: identify the group the admin selects for scheduled group posts.
- **How used:** `GET /me/groups` (id, name) to let the owner pick one group they admin.
- **Recommendation:** Exclude from first submission unless Groups is a launch feature.

---

## 4. Submission form answers

### 4.1 Allowed usage
> Our app is used by businesses that subscribe to AntcoreAI to manage their own Facebook Page, Instagram professional account and WhatsApp number. The business owner authorizes their own assets through Facebook Login for Business. We use Page/Instagram data only to provide the service to that business: customer messaging inbox with AI replies grounded in that business's knowledge, booking-request capture for team confirmation, CRM/funnel analytics, comment replies, and scheduled post publishing configured by the business. We do not sell data, do not use platform data for ad targeting, and do not share data between businesses. Each tenant's data is isolated. Users can disconnect at any time in our portal or Facebook Settings, and request deletion at https://antcore.ai/data-deletion.

### 4.2 Data handling
> **Storage:** Application and database hosted on Alibaba Cloud ECS in Singapore; business knowledge files in Alibaba OSS (Singapore). **Encryption:** HTTPS/TLS in transit; access tokens stored server-side only, never displayed in the portal or written to logs. **Access control:** authenticated portal login, role-based staff access, tenant-scoped queries on every request; sensitive identifiers (e.g. Malaysian IC) masked by default with audited reveal, and masked before any AI model call. **AI subprocessors:** Stripe (payments), Google Gemini, OpenAI, Anthropic Claude, Alibaba DashScope International (reranking), Perplexity (AI visibility checks), and Alibaba Cloud hosting/storage in Singapore; xAI Grok, DeepSeek and OpenRouter only when a business connects its own key (BYOK). Message text is processed solely to generate the reply. **Retention/deletion:** data kept while the business uses the service; disconnect deletes/de-activates tokens immediately; account closure deletes tenant data within 30 days; user deletion requests via https://antcore.ai/data-deletion completed within 30 days of verification. **Sharing:** no sale of data; no sharing between tenants; disclosure only to subprocessors above and where legally required. **Employee access:** limited to authorized engineering/support staff on a need-to-know basis, logged.

---

## 5. Reviewer instructions (paste into console; credentials only there)

> **Test account:** Portal login — email: [FILL in Meta console only], password: [FILL in Meta console only]. This account is a demo business ("[FILL: demo business name]") with knowledge already loaded. A test Facebook Page "[FILL: Page name]" (and linked Instagram professional account @[FILL]) is available to connect; please log in to Facebook with the test profile provided in this submission when prompted.
>
> **Steps:**
> 1. Go to https://antcore.ai/login and sign in with the test account.
> 2. On Dashboard → Platform performance overview → Facebook card → **Connect**. Read the guidance pop-out → **Continue to Meta**.
> 3. In the Meta dialog, log in with the test profile, select the business portfolio and the test Page, grant the requested permissions.
> 4. Back in AntcoreAI, if the Page picker appears, select the test Page. Dashboard Facebook card now shows **Connected** with the Page name.
> 5. Send a Messenger message to the test Page (e.g. "Hi, what are your opening hours?"). Within a minute the AI replies, and the conversation appears in AntcoreAI → Chatbot → Conversation.
> 6. Ask "I want to book tomorrow 2pm" — the bot collects the preference and states the team will confirm; the request appears in CRM → Booking requests as "Waiting for the team" (never auto-confirmed).
> 7. Social Publisher → create/schedule a post to the Page (or Turn on auto-post, describe content, set time) → post appears on the Page.
> 8. Repeat Connect for Instagram if reviewing IG permissions; send an Instagram DM and comment, see inbox + reply.
> 9. Disconnect: Dashboard/Social Publisher → disconnect the channel. Data deletion instructions: https://antcore.ai/data-deletion. Privacy policy: https://antcore.ai/privacy.
>
> Notes: The AI answers only from the demo business's knowledge and will say it doesn't know rather than invent prices. Replies may be in English/Bahasa Malaysia/Chinese matching the customer.

**Test asset setup (Angeline, before submitting):** create a clean demo tenant in portal with sample knowledge (services, prices, hours); create/choose a test Page you admin with a linked IG professional account; ensure the reviewer test profile admins that Page; pre-load one scheduled post draft. Do not use a real customer's Page/data.

---

## 6. Screencast script (shot by shot, ~2–3 minutes, narrate or caption each step)

1. (0:00) Portal login at antcore.ai/login with test account. Caption: "Business owner signs in to AntcoreAI."
2. (0:10) Dashboard, Facebook card "Not connected" → click **Connect** → guidance pop-out → **Continue to Meta**.
3. (0:25) Meta dialog: log in, select business portfolio + test Page, show permission list, approve. Caption each permission's purpose briefly.
4. (0:50) AntcoreAI Page picker → select Page → Dashboard shows **Connected** + Page name.
5. (1:05) Phone/second window: send Messenger message to Page → AI reply arrives → show same conversation in Chatbot inbox, staff handover button.
6. (1:30) Booking message → bot collects preference, says team confirms → CRM Booking requests "Waiting for the team" → click Confirm.
7. (1:50) Social Publisher: schedule post → show post live on Page. Comment on post → reply appears (if reviewing comment permissions).
8. (2:10) Instagram connect quick pass + DM reply (if reviewing IG permissions).
9. (2:30) Disconnect channel → show https://antcore.ai/data-deletion and /privacy.
Rules: no real customer data on screen; blur any personal profile details not needed; show the full Meta permission dialog, do not cut it out; record at readable resolution.

---

## 7. Facebook Login for Business configuration + redirect URIs

Create configuration: developers.facebook.com → antcoreAI → Facebook Login for Business → Configurations → Create:
- Assets: Business portfolio, Facebook Pages, Instagram professional accounts.
- Permissions: `public_profile, pages_show_list, pages_read_engagement, pages_read_user_content, pages_manage_engagement, pages_manage_posts, pages_messaging, pages_manage_metadata, business_management, ads_read, instagram_basic, instagram_content_publish, instagram_manage_comments, instagram_manage_messages`
- Copy Configuration ID → ECS `/opt/funnelai/.env`: `META_FACEBOOK_LOGIN_CONFIG_ID=<id>` (separate IG configuration → `META_INSTAGRAM_LOGIN_CONFIG_ID=<id>`), restart/redeploy. Until set, fallback classic login + guidance + picker works for app-role profiles only.

Valid OAuth Redirect URIs (Facebook Login settings, exact):
```
https://antcore.ai/api/channels/callback/facebook
https://antcore.ai/api/channels/callback/instagram
https://antcore.ai/api/channels/callback/facebook-groups
```

---

## 8. Common rejection reasons — avoidance

- **"We couldn't verify the use case"** → screencast must show login → connect → permission dialog → feature working, end to end, no cuts in the dialog.
- **Permission not demonstrated** → every requested permission must be exercised in screencast/reviewer steps; drop `ads_read` / groups first if not shown.
- **Privacy policy mismatch** → policy must name Meta data types and deletion route (now live at /privacy + /data-deletion); legal entity placeholder must be filled.
- **Test account broken** → test the exact reviewer credentials + Page the day you submit; keep them working until approval.
- **Asking for more than needed** → justifications above tie each permission to a visible feature; keep that mapping.
- **Business verification incomplete** → verify Antcore.ai portfolio; legal name/address/website consistent everywhere.

---

## 9. Placeholders Angeline must fill

1. Legal entity name (+ registration no. if she wants it shown) — privacy page + §1.
2. Monitored contact email confirmation (admin@antcore.ai assumed from existing privacy page — confirm mailbox is read).
3. App icon 1024×1024 upload; category confirmation.
4. Reviewer test portal account, test Page name, IG username — entered only in Meta console.
5. Login for Business Configuration ID(s) into ECS .env.
6. Screencast recording per §6.
