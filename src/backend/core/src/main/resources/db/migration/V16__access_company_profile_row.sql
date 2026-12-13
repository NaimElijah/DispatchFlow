-- The company's one profile row (FR-125, FR-184, ADR-104, #182). CompanyProfile has no ID of its
-- own, so it is stored under its constant key, which V2's company_profile_one_row CHECK pins
-- (CompanyProfile.KEY). The migration inserts it, so every environment -- a fresh deploy and the
-- tests alike -- has exactly one profile, and no code handles a missing one: a read that finds none
-- is a defect (ADR-188 amends ADR-126's "version before a first save": the profile exists before
-- any save, so every save of it sends If-Match). Its version is 0, a stored aggregate's first.
--
-- The defaults (to confirm with the team): a Hebrew company (FR-182, FR-382), a delivery day of
-- 08:00 to 20:00, and no default service time, because FR-184's setting waits for FR-89 so an order
-- given none is refused until then (BR-124).
INSERT INTO access.company_profile (
    id, version, name, language, default_window_opens, default_window_closes, default_service_time)
VALUES (
    '9ef759c1-f6c0-401c-b963-140ab41b4be2', 0, 'DispatchFlow', 'HEBREW', '08:00', '20:00', NULL);
