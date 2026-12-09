ALTER TABLE vendor_private.link
    ADD COLUMN created_by_employee_id uuid REFERENCES public.employees(id) ON DELETE SET NULL;

-- Resolve legacy links only when a single matching account already existed
-- when the link was issued. New links store the authenticated employee ID.
WITH legacy_issuers AS (
    SELECT l.id AS link_id, array_agg(e.id) AS employee_ids
    FROM vendor_private.link l
    JOIN public.employees e ON lower(e.email) = lower(l.created_by) AND e.created_at <= l.created_at
    GROUP BY l.id
    HAVING count(*) = 1
)
UPDATE vendor_private.link l
SET created_by_employee_id = legacy.employee_ids[1]
FROM legacy_issuers legacy
WHERE l.id = legacy.link_id;

-- The vendor connection cannot write to the staff inbox. This trigger
-- publishes only the completion notice associated with the submitted session.
CREATE FUNCTION vendor_private.notify_registration_link_issuer()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog
AS $$
DECLARE
    issuer_id uuid;
    previous_recipient text;
    previous_publisher text;
BEGIN
    SELECT e.id INTO issuer_id
    FROM vendor_private.link l
    JOIN public.employees e ON e.id = l.created_by_employee_id AND e.is_active
    WHERE l.id = NEW.link_id;

    IF issuer_id IS NOT NULL THEN
        -- Set custom parameters at execution time so a non-superuser can install this function.
        previous_recipient := current_setting('enterprise.recipient', true);
        previous_publisher := current_setting('enterprise.publisher', true);
        PERFORM set_config('enterprise.recipient', issuer_id::text, true);
        PERFORM set_config('enterprise.publisher', 'true', true);
        INSERT INTO enterprise_private.notification
            (recipient_id, type, title, message, priority, module, record_id, destination, event_key)
        VALUES (
            issuer_id,
            'GENERAL',
            'Vendor application submitted',
            'A vendor completed the registration form using a link you issued.',
            'NORMAL',
            'VENDOR',
            NEW.application_id,
            '/vendors?application=' || NEW.application_id::text,
            'vendor-link-submitted:' || NEW.application_id::text
        )
        ON CONFLICT (recipient_id, event_key) DO NOTHING;
        PERFORM set_config('enterprise.publisher', coalesce(previous_publisher, ''), true);
        PERFORM set_config('enterprise.recipient', coalesce(previous_recipient, ''), true);
    END IF;

    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION vendor_private.notify_registration_link_issuer() FROM PUBLIC;

CREATE TRIGGER vendor_registration_link_issuer_notice
    AFTER UPDATE OF submitted ON vendor_private.session
    FOR EACH ROW
    WHEN (NOT OLD.submitted AND NEW.submitted AND NEW.link_id IS NOT NULL AND NEW.application_id IS NOT NULL)
    EXECUTE FUNCTION vendor_private.notify_registration_link_issuer();
