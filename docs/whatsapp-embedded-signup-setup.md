# WhatsApp one-click connect (Embedded Signup) — setup guide

Customers connect WhatsApp with one button: **WhatsApp setup → Connect with Facebook**.
No WABA ID, phone number ID or token to copy. Manual setup stays under
**Advanced** only. The button stays off until the server configuration below
is done once (superuser only).

## 1. Meta console (once)

1. Go to developers.facebook.com → My Apps → **antcoreAI** (app ID in your records).
2. Add/open the **WhatsApp** product if it is not there yet.
3. Open **Facebook Login for Business → Configurations → Create Configuration**
   (Embedded Signup uses a Login for Business configuration).
4. Name it e.g. `AntcoreAI WhatsApp Embedded Signup`.
5. Permissions: `whatsapp_business_management`, `whatsapp_business_messaging`
   (plus `business_management` if Meta asks for it in the flow).
6. Login variations / assets: WhatsApp Business Account + phone number.
7. App domains / allowed domains must include `antcore.ai`
   (App Settings → Basic → App Domains; Facebook Login → Valid OAuth Redirect URIs
   should include `https://antcore.ai/` if the form requires one).
8. Save and copy the **Configuration ID** (a number, not a secret).

App Review note: `whatsapp_business_management` + `whatsapp_business_messaging`
need Advanced Access before customer businesses (people without an app role)
can finish the popup. Until then, app-role testers (you/Darryl) can test.

## 2. ECS server (once, Workbench — never paste secrets in chat)

In Alibaba Workbench on the ECS, edit `/opt/funnelai/.env` and set:

```
META_WHATSAPP_EMBEDDED_SIGNUP_CONFIG_ID=<configuration id from step 1>
META_APP_ID=<existing app id>
META_APP_SECRET=<existing app secret, only in .env>
```

Then recreate the app container so it picks up the new values:

```
cd /opt/funnelai && docker compose up -d --force-recreate antcore
```

## 3. Verify

1. Hard-refresh AntcoreAI → **WhatsApp setup**.
2. The big **Connect with Facebook** button is enabled, with 4 plain steps.
3. Click it, sign in, pick/create the business + WhatsApp number, verify the
   number in the Meta popup.
4. Back in AntcoreAI the status should show **Connected**, verified name,
   display phone, webhook subscribed, templates synced. Registration of the
   number for Cloud API is done automatically when needed (PIN generated and
   stored encrypted on the server, never shown).

If the button is still off and you are signed in as superuser, the page lists
exactly which server values are missing. Company admins/customers only see a
friendly "contact support" message — never server variable names.
