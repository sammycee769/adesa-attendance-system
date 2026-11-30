-- Keep the evidence on previously signed revisions and allow consent-only submissions.
alter table vendor_private.revision alter column signature_id drop not null;
alter table vendor_private.revision
    add constraint vendor_revision_signature_version
    check ((form_version = 'vendor-acquisition-v1') = (signature_id is not null));
