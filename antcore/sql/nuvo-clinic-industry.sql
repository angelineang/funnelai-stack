-- Nuvo Clinic (Raine Lim) is a beauty clinic, not real estate.
-- Industry code beauty is the existing Beauty & Wellness category.
-- Touches only tenant code demo-clinic, a company named Nuvo Clinic,
-- or the company signed in as rainelim. Safe to run more than once.
-- Does not change any other company.

UPDATE tenant AS t
SET industry_template = 'beauty'
WHERE t.industry_template IS DISTINCT FROM 'beauty'
  AND (
    t.code = 'demo-clinic'
    OR lower(btrim(t.name)) = 'nuvo clinic'
    OR t.id IN (
      SELECT u.tenant_id
      FROM portal_user u
      WHERE lower(btrim(u.username)) = 'rainelim'
    )
  );
