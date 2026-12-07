CREATE SCHEMA enterprise_private;
REVOKE ALL ON SCHEMA enterprise_private FROM PUBLIC;
CREATE TABLE enterprise_private.notification (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), recipient_id uuid NOT NULL REFERENCES public.employees(id),
 type varchar(40) NOT NULL, title varchar(160) NOT NULL, message varchar(1500) NOT NULL,
 priority varchar(12) NOT NULL CHECK(priority IN ('NORMAL','HIGH','URGENT')),
 module varchar(40) NOT NULL, record_id uuid, destination varchar(300) NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), read_at timestamptz,
 delivery_status varchar(16) NOT NULL DEFAULT 'PERSISTED', event_key varchar(200) NOT NULL,
 UNIQUE(recipient_id,event_key)
);
CREATE INDEX notification_inbox ON enterprise_private.notification(recipient_id,created_at DESC);
CREATE INDEX notification_unread ON enterprise_private.notification(recipient_id) WHERE read_at IS NULL;
CREATE TABLE enterprise_private.notification_preferences (
 employee_id uuid PRIMARY KEY REFERENCES public.employees(id), sound boolean NOT NULL DEFAULT false,
 volume numeric(3,2) NOT NULL DEFAULT .4 CHECK(volume BETWEEN 0 AND 1),
 desktop boolean NOT NULL DEFAULT false, email boolean NOT NULL DEFAULT true, mute_nonessential boolean NOT NULL DEFAULT false,
 disabled_categories text[] NOT NULL DEFAULT '{}'
);
CREATE TABLE enterprise_private.recruitment_access (
 employee_id uuid NOT NULL REFERENCES public.employees(id), subsidiary varchar(100) NOT NULL,
 PRIMARY KEY(employee_id,subsidiary)
);
CREATE TABLE enterprise_private.vacancy (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), title varchar(180) NOT NULL, subsidiary varchar(100) NOT NULL,
 status varchar(12) NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','PUBLISHED','CLOSED','ARCHIVED')),
 opens_at timestamptz NOT NULL, closes_at timestamptz NOT NULL CHECK(closes_at>opens_at),
 description text NOT NULL, responsibilities text NOT NULL, requirements text NOT NULL, qualifications text NOT NULL,
 employment_type varchar(50) NOT NULL, location varchar(200) NOT NULL, experience varchar(200) NOT NULL,
 salary_min numeric(14,2), salary_max numeric(14,2), currency varchar(3) NOT NULL DEFAULT 'NGN',
 questions jsonb NOT NULL DEFAULT '[]', created_by uuid NOT NULL REFERENCES public.employees(id),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 CHECK(salary_min IS NULL OR salary_min>=0), CHECK(salary_max IS NULL OR salary_max>=coalesce(salary_min,0))
);
CREATE INDEX vacancy_public ON enterprise_private.vacancy(subsidiary,closes_at) WHERE status='PUBLISHED';
CREATE TABLE enterprise_private.candidate (
 id uuid PRIMARY KEY, reference varchar(40) NOT NULL UNIQUE, vacancy_id uuid NOT NULL REFERENCES enterprise_private.vacancy(id),
 first_name varchar(100) NOT NULL,last_name varchar(100) NOT NULL,email varchar(254) NOT NULL,phone varchar(40) NOT NULL,
 location varchar(200) NOT NULL,qualification varchar(200) NOT NULL,experience numeric(4,1) NOT NULL CHECK(experience>=0),
 employer varchar(200),linkedin varchar(500),portfolio varchar(500),cover_letter text NOT NULL,answers jsonb NOT NULL,
 question_snapshot jsonb NOT NULL DEFAULT '[]',privacy_wording text NOT NULL,privacy_version varchar(40) NOT NULL,privacy_accepted_at timestamptz NOT NULL,
 status varchar(32) NOT NULL DEFAULT 'RECEIVED' CHECK(status IN ('RECEIVED','UNDER_REVIEW','SHORTLISTED','INTERVIEW_SCHEDULED','INTERVIEW_COMPLETED','OFFER_EXTENDED','HIRED','REJECTED','WITHDRAWN')),
 cv_name varchar(180) NOT NULL,cv_type varchar(100) NOT NULL,cv_bytes bytea NOT NULL,cv_sha256 varchar(64) NOT NULL,
 scan_status varchar(20) NOT NULL DEFAULT 'QUARANTINED' CHECK(scan_status IN ('QUARANTINED','CLEAN','REJECTED')),
 scan_retry_after timestamptz NOT NULL DEFAULT now(),
 scan_note varchar(1000),scan_by uuid REFERENCES public.employees(id),scan_at timestamptz,
 submitted_at timestamptz NOT NULL DEFAULT now(),UNIQUE(vacancy_id,email)
);
CREATE INDEX candidate_scan_queue ON enterprise_private.candidate(scan_retry_after,submitted_at) WHERE scan_status='QUARANTINED';
CREATE INDEX candidate_vacancy_date ON enterprise_private.candidate(vacancy_id,submitted_at DESC);
CREATE TABLE enterprise_private.recruitment_history (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,candidate_id uuid REFERENCES enterprise_private.candidate(id),
 vacancy_id uuid REFERENCES enterprise_private.vacancy(id),actor_id uuid REFERENCES public.employees(id),
 action varchar(50) NOT NULL,detail text NOT NULL,created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE enterprise_private.recruitment_note (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),candidate_id uuid NOT NULL REFERENCES enterprise_private.candidate(id),
 author_id uuid NOT NULL REFERENCES public.employees(id),body text NOT NULL,created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE enterprise_private.recruitment_interview (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),candidate_id uuid NOT NULL REFERENCES enterprise_private.candidate(id),
 starts_at timestamptz NOT NULL,duration_minutes integer NOT NULL CHECK(duration_minutes BETWEEN 5 AND 480),
 location varchar(500) NOT NULL,details text NOT NULL,created_by uuid NOT NULL REFERENCES public.employees(id),created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(candidate_id,starts_at,location)
);
CREATE TABLE enterprise_private.mail_outbox (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),event_key varchar(200) NOT NULL,recipient varchar(254) NOT NULL,
 recipient_employee_id uuid REFERENCES public.employees(id),candidate_id uuid REFERENCES enterprise_private.candidate(id),
 subject varchar(200) NOT NULL,body text NOT NULL,state varchar(20) NOT NULL DEFAULT 'PREVIEW',
 attempts integer NOT NULL DEFAULT 0,next_attempt timestamptz NOT NULL DEFAULT now(),created_at timestamptz NOT NULL DEFAULT now(),
 sent_at timestamptz,last_result varchar(150),UNIQUE(event_key,recipient)
);
CREATE TABLE enterprise_private.notification_bridge_state (id boolean PRIMARY KEY DEFAULT true CHECK(id),starts_at timestamptz NOT NULL DEFAULT now());
INSERT INTO enterprise_private.notification_bridge_state(id) VALUES(true);
CREATE TABLE enterprise_private.notification_bridge (event_key varchar(200) NOT NULL,recipient_id uuid NOT NULL REFERENCES public.employees(id),PRIMARY KEY(event_key,recipient_id));
CREATE TABLE enterprise_private.rate_limit (key_hash varchar(64) NOT NULL,bucket bigint NOT NULL,hits integer NOT NULL,PRIMARY KEY(key_hash,bucket));
ALTER TABLE enterprise_private.notification ENABLE ROW LEVEL SECURITY;
ALTER TABLE enterprise_private.notification FORCE ROW LEVEL SECURITY;
CREATE POLICY notification_read ON enterprise_private.notification FOR SELECT USING(recipient_id::text=current_setting('enterprise.recipient',true));
CREATE POLICY notification_update ON enterprise_private.notification FOR UPDATE USING(recipient_id::text=current_setting('enterprise.recipient',true)) WITH CHECK(recipient_id::text=current_setting('enterprise.recipient',true));
CREATE POLICY notification_insert ON enterprise_private.notification FOR INSERT WITH CHECK(current_setting('enterprise.publisher',true)='true' and recipient_id::text=current_setting('enterprise.recipient',true));
ALTER TABLE enterprise_private.notification_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE enterprise_private.notification_preferences FORCE ROW LEVEL SECURITY;
CREATE POLICY preferences_owner ON enterprise_private.notification_preferences USING(employee_id::text=current_setting('enterprise.recipient',true)) WITH CHECK(employee_id::text=current_setting('enterprise.recipient',true));
-- Recruitment tables have no grants to public/API roles. Staff access is further constrained by the API and subsidiary grants.
REVOKE ALL ON ALL TABLES IN SCHEMA enterprise_private FROM PUBLIC;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA enterprise_private FROM PUBLIC;
DO $$ DECLARE r text; BEGIN FOREACH r IN ARRAY ARRAY['anon','authenticated'] LOOP
 IF EXISTS(SELECT FROM pg_roles WHERE rolname=r) THEN EXECUTE format('REVOKE ALL ON SCHEMA enterprise_private FROM %I',r);END IF;
END LOOP;END $$;
