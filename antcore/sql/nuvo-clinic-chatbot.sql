-- One chatbot for Nuvo Clinic (Raine Lim). Safe to run more than once.
-- Industry code beauty is the existing Beauty & Wellness category.
-- Personality chatty is the value the create dialog stores for Chatty & Warm.
-- Provider openai is ChatGPT / GPT-4o, the direct model.
-- Greeting stays blank so the app uses its default greeting.
-- Picks one tenant: name Nuvo Clinic, else the rainelim login, else slug demo-clinic.
-- Does not insert when that tenant already has a chatbot.
-- Also sets that same company's colony to canopy and its monthly token quota
-- to 50,000,000. The update runs when the row already exists. Safe to repeat.
-- Does not change any other company.
-- Then points every chatbot still stored as azure-openai at ChatGPT.
-- That update covers every company, not only Nuvo. Other providers stay as they are.

INSERT INTO chatbot_agent (
    tenant_id,
    name,
    industry,
    language,
    llm_provider,
    greeting,
    personality,
    business_context,
    created_at
)
SELECT
    picked.id,
    'Nuvo Clinic',
    'beauty',
    'en',
    'openai',
    '',
    'chatty',
    '',
    NOW()
FROM (
    SELECT t.id
    FROM tenant t
    WHERE lower(btrim(t.name)) = 'nuvo clinic'
       OR t.code = 'demo-clinic'
       OR t.id IN (
           SELECT u.tenant_id
           FROM portal_user u
           WHERE lower(btrim(u.username)) = 'rainelim'
       )
    ORDER BY
        CASE
            WHEN lower(btrim(t.name)) = 'nuvo clinic' THEN 0
            WHEN t.id IN (
                SELECT u.tenant_id
                FROM portal_user u
                WHERE lower(btrim(u.username)) = 'rainelim'
            ) THEN 1
            WHEN t.code = 'demo-clinic' THEN 2
            ELSE 3
        END,
        t.id
    LIMIT 1
) picked
WHERE NOT EXISTS (
    SELECT 1
    FROM chatbot_agent existing
    WHERE existing.tenant_id = picked.id
);

-- Canopy is the existing top colony. Quota 50000000 is that colony's monthly allowance.
-- Same one-tenant pick as the insert above: name Nuvo Clinic, else rainelim, else demo-clinic.
UPDATE tenant AS t
SET colony = 'canopy',
    token_quota_month = 50000000
WHERE t.id = (
    SELECT picked.id
    FROM (
        SELECT t2.id
        FROM tenant t2
        WHERE lower(btrim(t2.name)) = 'nuvo clinic'
           OR t2.code = 'demo-clinic'
           OR t2.id IN (
               SELECT u.tenant_id
               FROM portal_user u
               WHERE lower(btrim(u.username)) = 'rainelim'
           )
        ORDER BY
            CASE
                WHEN lower(btrim(t2.name)) = 'nuvo clinic' THEN 0
                WHEN t2.id IN (
                    SELECT u.tenant_id
                    FROM portal_user u
                    WHERE lower(btrim(u.username)) = 'rainelim'
                ) THEN 1
                WHEN t2.code = 'demo-clinic' THEN 2
                ELSE 3
            END,
            t2.id
        LIMIT 1
    ) picked
)
AND (
    t.colony IS DISTINCT FROM 'canopy'
    OR t.token_quota_month IS DISTINCT FROM 50000000
);

UPDATE chatbot_agent
SET llm_provider = 'openai'
WHERE replace(lower(btrim(llm_provider)), '_', '-') IN ('azure-openai', 'azure');
