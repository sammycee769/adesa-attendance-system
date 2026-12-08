CREATE TABLE enterprise_private.solutions_vendor_referral (
    id uuid PRIMARY KEY,
    submitted_by uuid NOT NULL REFERENCES public.employees(id),
    submitted_at timestamptz NOT NULL DEFAULT now(),
    encrypted_answers bytea NOT NULL
);

CREATE INDEX solutions_vendor_referral_recent
    ON enterprise_private.solutions_vendor_referral (submitted_at DESC, id DESC);

REVOKE ALL ON enterprise_private.solutions_vendor_referral FROM PUBLIC;
ALTER TABLE enterprise_private.solutions_vendor_referral ENABLE ROW LEVEL SECURITY;
ALTER TABLE enterprise_private.solutions_vendor_referral FORCE ROW LEVEL SECURITY;

CREATE POLICY solutions_vendor_referral_submit ON enterprise_private.solutions_vendor_referral
    FOR INSERT WITH CHECK (submitted_by::text = current_setting('enterprise.referral_submitter', true));

CREATE POLICY solutions_vendor_referral_review ON enterprise_private.solutions_vendor_referral
    FOR SELECT USING (current_setting('enterprise.referral_review', true) = 'true');

DO $$
DECLARE
    api_role text;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated', 'service_role'] LOOP
        IF EXISTS (SELECT FROM pg_roles WHERE rolname = api_role) THEN
            EXECUTE format('REVOKE ALL ON enterprise_private.solutions_vendor_referral FROM %I', api_role);
        END IF;
    END LOOP;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'adesa_home_runtime') THEN
        GRANT SELECT, INSERT ON enterprise_private.solutions_vendor_referral TO adesa_home_runtime;
    END IF;
END $$;
