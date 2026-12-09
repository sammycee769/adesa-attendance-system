import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { apiRequest } from '../../api/client';
import { useAuth } from '../../auth/AuthProvider';
import './vendor-referrals.css';

const endpoint = '/api/v1/vendor-referrals';
const lagosTime = new Intl.DateTimeFormat('en-NG', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Africa/Lagos',
});

type Access = { canReview: boolean; acceptingReferrals: boolean };
type Answers = {
  staffName: string;
  department: string;
  vendorName: string;
  phone: string;
  trade: string;
  baseLocation: string;
  workLocations: string;
  workedDirectly: boolean;
  jobDescription: string;
  workLink: string;
  permissionConfirmed: boolean;
};
type Referral = { id: string; submittedAt: string; answers: Answers };
type ReferralPage = { referrals: Referral[]; nextCursor: string | null };

function ReferralForm({ staffName }: { staffName: string }) {
  const [workedDirectly, setWorkedDirectly] = useState('');
  const [requestId, setRequestId] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState('');
  const confirmation = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    if (saved) confirmation.current?.focus();
  }, [saved]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending) return;
    const form = event.currentTarget;
    const data = new FormData(form);
    const id = requestId ?? crypto.randomUUID();
    setRequestId(id);
    setSending(true);
    setError('');
    try {
      await apiRequest(endpoint, {
        method: 'POST',
        feedback: false,
        body: {
          requestId: id,
          department: data.get('department'),
          vendorName: data.get('vendorName'),
          phone: data.get('phone'),
          trade: data.get('trade'),
          baseLocation: data.get('baseLocation'),
          workLocations: data.get('workLocations'),
          workedDirectly: workedDirectly === 'yes',
          jobDescription: data.get('jobDescription'),
          workLink: data.get('workLink'),
          permissionConfirmed: data.has('permissionConfirmed'),
        },
      });
      setWorkedDirectly('');
      setRequestId(null);
      setSaved(true);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'The referral could not be saved.');
    } finally {
      setSending(false);
    }
  }

  if (saved) {
    return (
      <section className="card" aria-labelledby="vendor-referral-confirmation">
        <h2 id="vendor-referral-confirmation" ref={confirmation} tabIndex={-1}>Your vendor referral was submitted.</h2>
        <button className="button button-primary" type="button" onClick={() => setSaved(false)}>
          Submit another referral
        </button>
      </section>
    );
  }

  return (
    <section className="card">
      <h2>Recommend a vendor</h2>
      <form onSubmit={submit} className="vendor-referral-form">
        <fieldset disabled={sending}>
          <legend>Your full name and department</legend>
          <div className="form-field"><label>Full name<input value={staffName} readOnly /></label></div>
          <div className="form-field"><label>Department<input name="department" maxLength={120} required /></label></div>
        </fieldset>
        <fieldset disabled={sending}>
          <legend>Vendor details</legend>
          <div className="form-field"><label>Artisan or company name<input name="vendorName" maxLength={180} required /></label></div>
          <div className="form-field"><label>Vendor phone or WhatsApp number<input name="phone" type="tel" maxLength={32} required /></label></div>
          <div className="form-field">
            <label>Trade or services offered<textarea name="trade" rows={2} maxLength={500} required /></label>
          </div>
          <div className="form-field"><label>Where is the vendor based?<input name="baseLocation" maxLength={180} required /></label></div>
          <div className="form-field">
            <label>Which locations can the vendor work in?
              <textarea name="workLocations" rows={2} maxLength={500} aria-describedby="vendor-referral-locations" required />
            </label>
            <p id="vendor-referral-locations" className="hint">List Ikeja, Ibese or any other towns or states they cover. If unsure, enter Unsure.</p>
          </div>
        </fieldset>
        <fieldset disabled={sending}>
          <legend>Past work and permission</legend>
          <div className="form-field">
            <label>Have you worked with them directly?
              <select value={workedDirectly} onChange={event => setWorkedDirectly(event.target.value)} required>
                <option value="">Choose an answer</option><option value="yes">Yes</option><option value="no">No</option>
              </select>
            </label>
          </div>
          {workedDirectly === 'yes' && <div className="form-field">
            <label>Briefly describe the job<textarea name="jobDescription" rows={3} maxLength={1500} required /></label>
          </div>}
          <div className="form-field">
            <label>Link to photos or examples of past work (optional)<input name="workLink" type="url" maxLength={500} /></label>
          </div>
          <label className="vendor-referral-consent">
            <input name="permissionConfirmed" type="checkbox" required />
            <span>The vendor has agreed to share their contact details with ADESA Solutions.</span>
          </label>
        </fieldset>
        {error && <p role="alert">{error}</p>}
        <button className="button button-primary" type="submit" disabled={sending} aria-busy={sending}>{sending ? 'Submitting…' : 'Submit referral'}</button>
      </form>
    </section>
  );
}

function ReceivedReferrals() {
  const [page, setPage] = useState<ReferralPage | null>(null);
  const [cursor, setCursor] = useState<string | null>(null);
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    apiRequest<ReferralPage>(endpoint + (cursor ? '?before=' + encodeURIComponent(cursor) : ''), { signal: controller.signal })
      .then(result => { if (!controller.signal.aborted) setPage(result); })
      .catch((cause: unknown) => {
        if (!controller.signal.aborted) setError(cause instanceof Error ? cause.message : 'Referrals could not be loaded.');
      });
    return () => controller.abort();
  }, [cursor, retry]);

  return (
    <section className="card vendor-referral-review">
      <h2>Received referrals</h2>
      {error ? <div>
        <p role="alert">{error}</p>
        <button className="button button-secondary" onClick={() => { setError(''); setRetry(value => value + 1); }}>Try again</button>
      </div> : !page ? <p role="status">Loading referrals…</p> : <>
        {page.referrals.length === 0 && <p>No referrals on this page.</p>}
        {page.referrals.map(({ id, submittedAt, answers }) => (
          <details key={id}>
            <summary>{answers.vendorName} <span>{lagosTime.format(new Date(submittedAt))}</span></summary>
            <dl>
              <dt>Referred by</dt><dd>{answers.staffName} · {answers.department}</dd>
              <dt>Phone or WhatsApp</dt><dd>{answers.phone}</dd>
              <dt>Trade or services</dt><dd>{answers.trade}</dd>
              <dt>Based in</dt><dd>{answers.baseLocation}</dd>
              <dt>Work locations</dt><dd>{answers.workLocations}</dd>
              <dt>Worked with the vendor directly</dt><dd>{answers.workedDirectly ? 'Yes' : 'No'}</dd>
              {answers.jobDescription && <><dt>Job description</dt><dd>{answers.jobDescription}</dd></>}
              {answers.workLink && <><dt>Examples of past work</dt><dd><a href={answers.workLink} target="_blank" rel="noopener noreferrer">Open past work link</a></dd></>}
              <dt>Permission to share contact details</dt><dd>{answers.permissionConfirmed ? 'Confirmed' : 'Unconfirmed'}</dd>
            </dl>
          </details>
        ))}
        <div className="button-row">
          {cursor && <button className="button button-secondary" onClick={() => { setPage(null); setCursor(null); }}>Back to latest</button>}
          {page.nextCursor && <button className="button button-secondary" onClick={() => { setPage(null); setCursor(page.nextCursor); }}>Older referrals</button>}
        </div>
      </>}
    </section>
  );
}

export function VendorReferralsPage() {
  const { user } = useAuth();
  const [access, setAccess] = useState<Access | null>(null);
  const [error, setError] = useState('');
  const [searchParams, setSearchParams] = useSearchParams();
  const review = searchParams.get('view') === 'received';

  useEffect(() => {
    const controller = new AbortController();
    apiRequest<Access>(endpoint + '/access', { signal: controller.signal })
      .then(result => { if (!controller.signal.aborted) setAccess(result); })
      .catch((cause: unknown) => {
        if (!controller.signal.aborted) setError(cause instanceof Error ? cause.message : 'Vendor referrals could not be loaded.');
      });
    return () => controller.abort();
  }, []);

  return (
    <div className="dashboard vendor-referrals">
      <header>
        <h1>Vendors and Contractor Referral Form</h1>
        <p>Recommend vendors, artisans and contractors for current and future ADESA Solutions projects. Ikeja and Ibese are current priorities. We also welcome referrals for other locations.</p>
        <p>We especially welcome referrals for carpenters, tilers, furniture and cabinet makers, masons, plumbers, electricians, welders and general contractors.</p>
        <p>Submit one response per vendor and get their permission before sharing their contact details.</p>
      </header>
      {error ? <p role="alert">{error}</p> : !access ? <p role="status">Loading vendor referrals…</p> : !access.acceptingReferrals
        ? <p role="status">Vendor referrals are currently unavailable.</p> : <>
          {access.canReview && <nav className="button-row" aria-label="Vendor referral views">
            <button aria-pressed={!review} className={`button button-${review ? 'secondary' : 'primary'}`} onClick={() => setSearchParams({})}>Recommend a vendor</button>
            <button aria-pressed={review} className={`button button-${review ? 'primary' : 'secondary'}`} onClick={() => setSearchParams({ view: 'received' })}>Received referrals</button>
          </nav>}
          {review && access.canReview ? <ReceivedReferrals /> : <ReferralForm staffName={user?.fullName ?? ''} />}
        </>}
    </div>
  );
}
