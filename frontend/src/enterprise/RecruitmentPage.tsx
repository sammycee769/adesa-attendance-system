import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { apiRequest, apiDownload } from "../api/client";
import { fetchEmployees } from "../api/admin";
import "./enterprise.css";
type Row = Record<string, any>;
const base = "/api/v1/recruitment";
const sites = [
  "ADESA Holdings",
  "ADESA Energy",
  "ADESA Media",
  "ADESA Distribution",
  "ADESA Solutions",
];
const statuses = [
  "RECEIVED",
  "UNDER_REVIEW",
  "SHORTLISTED",
  "INTERVIEW_SCHEDULED",
  "INTERVIEW_COMPLETED",
  "OFFER_EXTENDED",
  "HIRED",
  "REJECTED",
  "WITHDRAWN",
];
const mailStateLabels: Record<string, string> = {
  PREVIEW: "Queued",
  RETRY: "Retry scheduled",
  SENDING: "Sending",
  SENT: "Accepted by provider",
  SUPPRESSED: "Suppressed",
  FAILED: "Failed",
  REVIEW: "Needs review",
};
const emptyInterview = () => ({
  starts_at: "",
  duration_minutes: 30,
  location: "",
  details: "",
});
type InterviewEmail = {
  from: string;
  to: string;
  subject: string;
  message: string;
  details: string;
  closing: string;
};
const fresh = () => ({
  title: "",
  subsidiary: sites[0],
  status: "DRAFT",
  opens_at: new Date().toISOString(),
  closes_at: new Date(Date.now() + 2592000000).toISOString(),
  description: "",
  responsibilities: "",
  requirements: "",
  qualifications: "",
  employment_type: "Full time",
  location: "",
  experience: "",
  salary_min: "",
  salary_max: "",
  currency: "NGN",
  questions: [] as Row[],
});
function local(value: string) {
  if (!value) return "";
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 16);
}
function download(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob),
    a = document.createElement("a");
  a.href = url;
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
function Label({
  name,
  children,
}: {
  name: string;
  children: React.ReactNode;
}) {
  return (
    <label>
      {name}
      {children}
    </label>
  );
}
function VacancyEditor({
  initial,
  allowed,
  busy,
  onSave,
  onCancel,
}: {
  initial: Row;
  allowed: string[];
  busy: boolean;
  onSave: (v: Row) => void;
  onCancel: () => void;
}) {
  const [data, setData] = useState<Row>(initial);
  const put = (key: string, value: unknown) =>
    setData({ ...data, [key]: value });
  const question = (index: number, key: string, value: unknown) =>
    put(
      "questions",
      data.questions.map((q: Row, n: number) =>
        n === index ? { ...q, [key]: value } : q,
      ),
    );
  const fields: [string, string][] = [
    ["title", "Position title"],
    ["employment_type", "Employment type"],
    ["location", "Location"],
    ["experience", "Experience requirements"],
    ["salary_min", "Salary minimum (optional)"],
    ["salary_max", "Salary maximum (optional)"],
    ["currency", "Currency"],
  ];
  return (
    <form
      className="enterprise-card"
      onSubmit={(e) => {
        e.preventDefault();
        onSave(data);
      }}
    >
      <h2>{data.id ? "Edit vacancy" : "Create vacancy"}</h2>
      <div className="enterprise-grid">
        {fields.map(([key, name]) => (
          <Label key={key} name={name}>
            <input
              required={!key.startsWith("salary")}
              type={key.startsWith("salary") ? "number" : "text"}
              min="0"
              step=".01"
              value={data[key] ?? ""}
              onChange={(e) => put(key, e.target.value)}
            />
          </Label>
        ))}
        <Label name="Subsidiary">
          <select
            value={data.subsidiary}
            onChange={(e) => put("subsidiary", e.target.value)}
          >
            {allowed.map((s) => (
              <option key={s}>{s}</option>
            ))}
          </select>
        </Label>
        <Label name="Vacancy status">
          <select
            value={data.status}
            onChange={(e) => put("status", e.target.value)}
          >
            {["DRAFT", "PUBLISHED", "CLOSED", "ARCHIVED"].map((s) => (
              <option key={s}>{s}</option>
            ))}
          </select>
        </Label>
        {["opens_at", "closes_at"].map((key) => (
          <Label
            key={key}
            name={
              key === "opens_at" ? "Applications open" : "Applications close"
            }
          >
            <input
              type="datetime-local"
              required
              value={local(data[key])}
              onChange={(e) => {
                if (e.target.value)
                  put(key, new Date(e.target.value).toISOString());
              }}
            />
          </Label>
        ))}
        {(
          [
            ["description", "Job description"],
            ["responsibilities", "Responsibilities"],
            ["requirements", "Requirements"],
            ["qualifications", "Qualifications"],
          ] as const
        ).map(([key, name]) => (
          <Label key={key} name={name}>
            <textarea
              required
              value={data[key]}
              onChange={(e) => put(key, e.target.value)}
            />
          </Label>
        ))}
      </div>
      <h3>Additional application questions</h3>
      {data.questions.map((q: Row, index: number) => (
        <fieldset key={q.id}>
          <legend>Question {index + 1}</legend>
          <Label name="Question">
            <input
              required
              value={q.label}
              onChange={(e) => question(index, "label", e.target.value)}
            />
          </Label>
          <Label name="Answer type">
            <select
              value={q.type}
              onChange={(e) => question(index, "type", e.target.value)}
            >
              <option value="TEXT">Written answer</option>
              <option value="YES_NO">Yes / No</option>
              <option value="CHOICE">Multiple choice</option>
            </select>
          </Label>
          {q.type === "CHOICE" && (
            <Label name="Choices (one per line)">
              <textarea
                value={q.options.join("\n")}
                onChange={(e) =>
                  question(index, "options", e.target.value.split("\n"))
                }
              />
            </Label>
          )}
          <label>
            <input
              type="checkbox"
              checked={q.required}
              onChange={(e) => question(index, "required", e.target.checked)}
            />
            Required answer
          </label>
          <button
            type="button"
            onClick={() =>
              put(
                "questions",
                data.questions.filter((_: Row, n: number) => n !== index),
              )
            }
          >
            Remove question
          </button>
        </fieldset>
      ))}
      <button
        type="button"
        disabled={data.questions.length >= 15}
        onClick={() =>
          put("questions", [
            ...data.questions,
            {
              id: crypto.randomUUID(),
              label: "",
              type: "TEXT",
              required: false,
              options: [],
            },
          ])
        }
      >
        Add question
      </button>
      <div className="enterprise-actions">
        <button className="button button-primary" disabled={busy}>
          Save vacancy
        </button>
        <button type="button" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </form>
  );
}
export function RecruitmentPage() {
  const [query] = useSearchParams();
  const [access, setAccess] = useState<Row | null>(null),
    [tab, setTab] = useState("Applications"),
    [vacancies, setVacancies] = useState<Row[]>([]),
    [applications, setApplications] = useState<Row>({ items: [], total: 0 }),
    [profile, setProfile] = useState<Row | null>(null),
    [editor, setEditor] = useState<Row | null>(null),
    [filters, setFilters] = useState({
      search: "",
      subsidiary: "",
      vacancy: "",
      status: "",
      from: "",
      to: "",
    }),
    [page, setPage] = useState(0),
    [revision, setRevision] = useState(0),
    [error, setError] = useState(""),
    [message, setMessage] = useState(""),
    [busy, setBusy] = useState(false),
    [newStatus, setNewStatus] = useState("UNDER_REVIEW"),
    [reason, setReason] = useState(""),
    [note, setNote] = useState(""),
    [email, setEmail] = useState({ subject: "", body: "" }),
    [interview, setInterview] = useState(emptyInterview),
    [emailDraft, setInterviewEmail] = useState<(InterviewEmail & { applicationId: string }) | null>(null),
    [reviewRequested, setReviewingInterview] = useState(false),
    [grants, setGrants] = useState<Row[]>([]),
    [people, setPeople] = useState<Row[]>([]),
    [employee, setEmployee] = useState(""),
    [grantSite, setGrantSite] = useState(sites[0]);
  const interviewEmail = emailDraft && emailDraft.applicationId === profile?.id ? emailDraft : null;
  const reviewingInterview = reviewRequested && interviewEmail !== null;
  const pendingMessage = useRef<{
    applicationId: string;
    subject: string;
    body: string;
    key: string;
  } | null>(null);
  const params = new URLSearchParams(
    Object.fromEntries(
      Object.entries({ ...filters, page: String(page) }).filter(
        ([, value]) => value,
      ),
    ),
  ).toString();
  async function work(action: () => Promise<void>) {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await action();
      setRevision((n) => n + 1);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function open(id: string) {
    const candidate = await apiRequest<Row>(`${base}/applications/${id}`);
    if (profile?.id !== id) {
      setEmail({ subject: "", body: "" });
      setInterview(emptyInterview());
      setInterviewEmail(null);
      setReviewingInterview(false);
      pendingMessage.current = null;
    }
    setProfile(candidate);
    setNewStatus(candidate.status);
    setNote("");
    setReason("");
  }
  useEffect(() => {
    const controller = new AbortController();
    void apiRequest<Row>(`${base}/access`, { signal: controller.signal })
      .then(setAccess)
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message);
      });
    return () => controller.abort();
  }, []);
  useEffect(() => {
    if (!access?.allowed) return;
    const controller = new AbortController();
    void Promise.all([
      apiRequest<Row[]>(`${base}/vacancies`, { signal: controller.signal }),
      apiRequest<Row>(`${base}/applications?${params}`, {
        signal: controller.signal,
      }),
    ])
      .then(([v, a]) => {
        setVacancies(v);
        setApplications(a);
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message);
      });
    return () => controller.abort();
  }, [access, params, revision]);
  const applicationId = query.get("application");
  useEffect(() => {
    if (access?.allowed && applicationId)
      void open(applicationId).catch((e) => setError(e.message));
  }, [access, applicationId]);
  useEffect(() => {
    const refresh = () => setRevision((n) => n + 1);
    const timer = setInterval(refresh, 20000);
    window.addEventListener("recruitment-change", refresh);
    return () => {
      clearInterval(timer);
      window.removeEventListener("recruitment-change", refresh);
    };
  }, []);
  useEffect(() => {
    if (tab === "Access" && access?.administrator) {
      void fetchEmployees({ active: true })
        .then(setPeople)
        .catch((e) => setError(e.message));
    }
    if (tab === "Access" && access?.administrator)
      void apiRequest<Row[]>(`${base}/access/grants`)
        .then(setGrants)
        .catch((e) => setError(e.message));
  }, [access, tab, revision]);
  const setFilter = (key: string, value: string) => {
    setFilters({ ...filters, [key]: value });
    setPage(0);
  };
  const mutate = async (
    path: string,
    body: Row,
    method: "POST" | "PUT" = "POST",
  ) => {
    await apiRequest(`${base}${path}`, { method, body });
    if (profile) await open(profile.id);
  };
  function submitInterview(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!profile || busy) return;
    const applicationId = String(profile.id);
    const endpoint = `${base}/applications/${applicationId}/interviews`;
    void work(async () => {
      if (!Number.isFinite(Date.parse(interview.starts_at)) || Date.parse(interview.starts_at) <= Date.now()) {
        throw new Error("Choose a future interview date and time.");
      }
      const location = interview.location.trim();
      if (!location) throw new Error("Enter a location or meeting link.");
      const slot = { ...interview, location };
      if (!reviewingInterview || !interviewEmail) {
        const preview = await apiRequest<InterviewEmail>(`${endpoint}/preview`, {
          method: "POST",
          body: slot,
        });
        setInterviewEmail(draft => {
          const edited = draft?.applicationId === applicationId ? draft : preview;
          return {
            ...preview,
            subject: edited.subject,
            message: edited.message,
            closing: edited.closing,
            applicationId,
          };
        });
        setReviewingInterview(true);
        return;
      }
      await mutate(`/applications/${applicationId}/interviews`, {
        ...slot,
        email_subject: interviewEmail.subject,
        email_message: interviewEmail.message,
        email_closing: interviewEmail.closing,
      });
      setInterview(emptyInterview());
      setInterviewEmail(null);
      setReviewingInterview(false);
      setMessage("Interview saved and invitation queued.");
    });
  }
  if (access && !access.allowed)
    return (
      <section className="enterprise-card">
        <h1>Recruitment access required</h1>
        <p>
          A System Administrator must grant access to the relevant subsidiary.
        </p>
      </section>
    );
  return (
    <div className="enterprise-page">
      <header className="enterprise-heading">
        <div>
          <p>PEOPLE &amp; OPPORTUNITIES</p>
          <h1>Careers &amp; Recruitment</h1>
          <p>Manage vacancies and build the ADESA team.</p>
        </div>
        <button
          className="button button-primary"
          disabled={!access?.allowed}
          onClick={() => {
            setTab("Vacancies");
            setEditor({
              ...fresh(),
              subsidiary: access?.administrator
                ? sites[0]
                : (access?.subsidiaries?.[0] ?? sites[0]),
            });
          }}
        >
          Create vacancy
        </button>
      </header>
      {error && (
        <p role="alert" className="error-banner">
          {error}
        </p>
      )}
      {message && <p role="status">{message}</p>}
      <nav className="enterprise-actions" aria-label="Recruitment sections">
        {[
          "Applications",
          "Vacancies",
          ...(access?.administrator ? ["Access"] : []),
        ].map((name) => (
          <button
            key={name}
            aria-pressed={name === tab}
            onClick={() => {
              setTab(name);
              setProfile(null);
            }}
          >
            {name}
          </button>
        ))}
      </nav>
      {tab === "Vacancies" && (
        <>
          <section className="enterprise-card">
            <h2>Vacancies</h2>
            <div className="enterprise-table">
              <table>
                <thead>
                  <tr>
                    <th>Position</th>
                    <th>Subsidiary</th>
                    <th>Status</th>
                    <th>Closing</th>
                    <th>Applications</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {vacancies.map((v) => (
                    <tr key={v.id}>
                      <td>{v.title}</td>
                      <td>{v.subsidiary}</td>
                      <td>{v.status}</td>
                      <td>{new Date(v.closes_at).toLocaleString()}</td>
                      <td>{v.application_count}</td>
                      <td>
                        <button onClick={() => setEditor(v)}>Edit</button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {!vacancies.length && <p>No vacancies yet.</p>}
          </section>
          {editor && (
            <VacancyEditor
              key={editor.id ?? "new"}
              initial={editor}
              allowed={
                access?.administrator ? sites : (access?.subsidiaries ?? [])
              }
              busy={busy}
              onCancel={() => setEditor(null)}
              onSave={(value) =>
                void work(async () => {
                  await apiRequest(
                    `${base}/vacancies${value.id ? "/" + value.id : ""}`,
                    { method: value.id ? "PUT" : "POST", body: value },
                  );
                  setEditor(null);
                  setMessage("Vacancy saved.");
                })
              }
            />
          )}
        </>
      )}
      {tab === "Applications" && !profile && (
        <section className="enterprise-card">
          <h2>Candidate applications</h2>
          <div className="enterprise-filters">
            <Label name="Search">
              <input
                value={filters.search}
                onChange={(e) => setFilter("search", e.target.value)}
              />
            </Label>
            <Label name="Subsidiary">
              <select
                value={filters.subsidiary}
                onChange={(e) => setFilter("subsidiary", e.target.value)}
              >
                <option value="">All authorised subsidiaries</option>
                {sites.map((s) => (
                  <option key={s}>{s}</option>
                ))}
              </select>
            </Label>
            <Label name="Vacancy">
              <select
                value={filters.vacancy}
                onChange={(e) => setFilter("vacancy", e.target.value)}
              >
                <option value="">All vacancies</option>
                {vacancies.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.title}
                  </option>
                ))}
              </select>
            </Label>
            <Label name="Status">
              <select
                value={filters.status}
                onChange={(e) => setFilter("status", e.target.value)}
              >
                <option value="">All statuses</option>
                {statuses.map((s) => (
                  <option key={s}>{s}</option>
                ))}
              </select>
            </Label>
            {["from", "to"].map((key) => (
              <Label key={key} name={key === "from" ? "From" : "To"}>
                <input
                  type="date"
                  value={filters[key as "from" | "to"]}
                  onChange={(e) => setFilter(key, e.target.value)}
                />
              </Label>
            ))}
          </div>
          <button
            disabled={busy}
            onClick={() =>
              void work(async () =>
                download(
                  await apiDownload(
                    `${base}/applications/export.csv?${params}`,
                    { contentType: "text/csv" },
                  ),
                  "adesa-recruitment.csv",
                ),
              )
            }
          >
            Export authorised report
          </button>
          <div className="enterprise-table">
            <table>
              <thead>
                <tr>
                  <th>Candidate</th>
                  <th>Position</th>
                  <th>Subsidiary</th>
                  <th>Submitted</th>
                  <th>Status</th>
                  <th>CV</th>
                </tr>
              </thead>
              <tbody>
                {applications.items.map((c: Row) => (
                  <tr key={c.id}>
                    <td>
                      <button onClick={() => void work(() => open(c.id))}>
                        {c.first_name} {c.last_name}
                      </button>
                      <small style={{ display: "block" }}>{c.reference}</small>
                    </td>
                    <td>{c.title}</td>
                    <td>{c.subsidiary}</td>
                    <td>{new Date(c.submitted_at).toLocaleString()}</td>
                    <td>{c.status}</td>
                    <td>{c.scan_status}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!applications.items.length && (
            <p>No applications match these filters.</p>
          )}
          <div className="enterprise-actions">
            <button disabled={page === 0} onClick={() => setPage((n) => n - 1)}>
              Previous
            </button>
            <span>
              {applications.total} applications · Page {page + 1}
            </span>
            <button
              disabled={(page + 1) * 25 >= applications.total}
              onClick={() => setPage((n) => n + 1)}
            >
              Next
            </button>
          </div>
        </section>
      )}
      {tab === "Applications" && profile && (
        <>
          <section className="enterprise-card">
            <button onClick={() => setProfile(null)}>
              Back to applications
            </button>
            <button disabled={busy} onClick={()=>void work(()=>open(profile.id))}>Refresh application</button>
            <h2>
              {profile.first_name} {profile.last_name}
            </h2>
            <p>
              {profile.title} · {profile.subsidiary} · {profile.reference}
            </p>
            <div className="enterprise-grid">
              {[
                "email",
                "phone",
                "location",
                "qualification",
                "experience",
                "employer",
                "linkedin",
                "portfolio",
                "status",
              ].map((key) => (
                <div key={key}>
                  <strong>{key.replaceAll("_", " ")}</strong>
                  <p>{String(profile[key] || "Not provided")}</p>
                </div>
              ))}
            </div>
            <h3>Suitability statement</h3>
            <p style={{ whiteSpace: "pre-wrap" }}>{profile.cover_letter}</p>
            <h3>Additional answers</h3>
            {(profile.question_snapshot ?? []).map((q: Row) => (
              <div key={q.id}>
                <strong>{q.label}</strong>
                <p>{profile.answers?.[q.id] || "Not provided"}</p>
              </div>
            ))}
            <p>
              Privacy acknowledged:{" "}
              {new Date(profile.privacy_accepted_at).toLocaleString()} ·{" "}
              {profile.privacy_version}
            </p>
            <p>{profile.privacy_wording}</p>
            <p>CV: {profile.cv_name} · {profile.scan_status}</p>
            <p>
              {profile.scan_note || "Awaiting malware scanning"}
              {profile.scan_at && ` · ${new Date(profile.scan_at).toLocaleString()}`}
            </p>
            <button
              disabled={busy || profile.scan_status !== "CLEAN"}
              onClick={() =>
                void work(async () =>
                  download(
                    await apiDownload(`${base}/applications/${profile.id}/cv`, {
                      contentType: profile.cv_type,
                    }),
                    profile.cv_name,
                  ),
                )
              }
            >
              Download CV
            </button>
            {profile.scan_status !== "CLEAN" && (
              <p>
                {profile.scan_status === "REJECTED"
                  ? "Malware scanning blocked this file."
                  : "Download is blocked until malware scanning clears this file."}
              </p>
            )}
          </section>
          <section className="enterprise-card">
            <h2>Review application</h2>
            <Label name="Application status">
              <select
                value={newStatus}
                onChange={(e) => setNewStatus(e.target.value)}
              >
                {statuses.map((s) => (
                  <option key={s}>{s}</option>
                ))}
              </select>
            </Label>
            <Label name="Reason / comments">
              <textarea
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
            </Label>
            <button
              disabled={busy}
              onClick={() =>
                void work(() =>
                  mutate(
                    `/applications/${profile.id}/status`,
                    { status: newStatus, reason },
                    "PUT",
                  ),
                )
              }
            >
              Update status
            </button>
            <h3>Private recruitment notes</h3>
            {profile.notes.map((n: Row) => (
              <article key={n.id}>
                <p>{n.body}</p>
                <small>
                  {n.author} · {new Date(n.created_at).toLocaleString()}
                </small>
              </article>
            ))}
            <Label name="Add private note">
              <textarea
                value={note}
                onChange={(e) => setNote(e.target.value)}
              />
            </Label>
            <button
              disabled={busy || !note.trim()}
              onClick={() =>
                void work(() =>
                  mutate(`/applications/${profile.id}/notes`, { body: note }),
                )
              }
            >
              Save note
            </button>
          </section>
          <section className="enterprise-card">
            <h2>Schedule interview</h2>
            <p id="interview-timezone" className="enterprise-help">
              Times are shown in your device time zone
              {" "}({Intl.DateTimeFormat().resolvedOptions().timeZone}).
              Add the venue or paste an existing meeting link.
            </p>
            <form onSubmit={submitInterview}>
              <fieldset className="interview-slot" disabled={busy || reviewingInterview}>
                <Label name="Interview date and time">
                  <input
                    required
                    type="datetime-local"
                    aria-describedby="interview-timezone"
                    value={local(interview.starts_at)}
                    onChange={(e) => setInterview({
                      ...interview,
                      starts_at: e.target.value ? new Date(e.target.value).toISOString() : "",
                    })}
                  />
                </Label>
                <Label name="Duration (minutes)">
                  <input
                    required
                    type="number"
                    step="1"
                    min="5"
                    max="480"
                    value={interview.duration_minutes}
                    onChange={(e) =>
                      setInterview({
                        ...interview,
                        duration_minutes: Number(e.target.value),
                      })
                    }
                  />
                </Label>
                <Label name="Location or meeting link">
                  <input
                    required
                    value={interview.location}
                    onChange={(e) =>
                      setInterview({ ...interview, location: e.target.value })
                    }
                  />
                </Label>
                <Label name="Invitation details">
                  <textarea
                    value={interview.details}
                    onChange={(e) =>
                      setInterview({ ...interview, details: e.target.value })
                    }
                  />
                </Label>
              </fieldset>
              {reviewingInterview && interviewEmail && (
                <div className="interview-email-review">
                  <h3>Review interview email</h3>
                  <p className="enterprise-help">
                    Edit the subject, message and sign-off before queuing the invitation.
                  </p>
                  <dl>
                    <dt>From</dt><dd>{interviewEmail.from}</dd>
                    <dt>To</dt><dd>{interviewEmail.to}</dd>
                  </dl>
                  <Label name="Invitation subject">
                    <input required maxLength={180} value={interviewEmail.subject} onChange={(e) =>
                      setInterviewEmail({ ...interviewEmail, subject: e.target.value })
                    } />
                  </Label>
                  <Label name="Invitation message">
                    <textarea required maxLength={10000} value={interviewEmail.message} onChange={(e) =>
                      setInterviewEmail({ ...interviewEmail, message: e.target.value })
                    } />
                  </Label>
                  <h4>Interview details included in the email</h4>
                  <p className="interview-email-details">{interviewEmail.details}</p>
                  <Label name="Invitation sign-off (optional)">
                    <textarea maxLength={5000} value={interviewEmail.closing} onChange={(e) =>
                      setInterviewEmail({ ...interviewEmail, closing: e.target.value })
                    } />
                  </Label>
                </div>
              )}
              <div className="enterprise-actions">
                {reviewingInterview && (
                  <button type="button" disabled={busy} onClick={() => setReviewingInterview(false)}>
                    Edit interview details
                  </button>
                )}
                <button
                  className="button button-primary"
                  disabled={busy || !interview.starts_at || !interview.location.trim()
                    || (reviewingInterview && (!interviewEmail?.subject.trim() || !interviewEmail?.message.trim()))}
                >
                  {reviewingInterview ? "Schedule and queue invitation" : "Review email"}
                </button>
              </div>
            </form>
            <h3>Candidate communication</h3>
            <p>Messages are queued for the configured HR mailbox.</p>
            <Label name="Subject">
              <input
                value={email.subject}
                onChange={(e) =>
                  setEmail({ ...email, subject: e.target.value })
                }
              />
            </Label>
            <Label name="Message">
              <textarea
                value={email.body}
                onChange={(e) => setEmail({ ...email, body: e.target.value })}
              />
            </Label>
            <button
              disabled={busy || !email.subject.trim() || !email.body.trim()}
              onClick={() =>
                void work(async () => {
                  const old = pendingMessage.current;
                  const key = old && old.applicationId === profile.id &&
                    old.subject === email.subject && old.body === email.body
                    ? old.key
                    : crypto.randomUUID();
                  pendingMessage.current = { applicationId: profile.id, ...email, key };
                  await mutate(`/applications/${profile.id}/communications`, {
                    ...email,
                    event_key: key,
                  });
                  pendingMessage.current = null;
                  setEmail({ subject: "", body: "" });
                  setMessage("Candidate email queued.");
                })
              }
            >
              Queue candidate message
            </button>
            <h3>Email delivery</h3>
            {(profile.communications ?? []).map((mail: Row) => (
              <p key={mail.id}>
                {mail.subject} · {mailStateLabels[mail.state] ?? mail.state} ·{" "}
                {mail.attempts} attempts
                {mail.sent_at && ` · ${new Date(mail.sent_at).toLocaleString()}`}
                {mail.last_result && mail.state !== "SENT" && ` · ${mail.last_result}`}
              </p>
            ))}
            <h3>Interview history</h3>
            {profile.interviews.map((i: Row) => (
              <p key={i.id}>
                {new Date(i.starts_at).toLocaleString()} · {i.location} ·{" "}
                {i.duration_minutes} minutes
              </p>
            ))}
            <h3>Application history</h3>
            {profile.history.map((h: Row, index: number) => (
              <p key={index}>
                {new Date(h.created_at).toLocaleString()} · {h.action} ·{" "}
                {h.detail}
              </p>
            ))}
          </section>
        </>
      )}
      {tab === "Access" && access?.administrator && (
        <section className="enterprise-card">
          <h2>Recruitment permissions</h2>
          <p>
            Administrators have group-wide access. Grant other users access to
            each subsidiary explicitly.
          </p>
          <Label name="Employee">
            <select
              value={employee}
              onChange={(e) => setEmployee(e.target.value)}
            >
              <option value="">Choose an employee</option>
              {people.map((person) => (
                <option value={person.id} key={person.id}>
                  {person.fullName} · {person.employeeNumber}
                </option>
              ))}
            </select>
          </Label>
          <Label name="Subsidiary">
            <select
              value={grantSite}
              onChange={(e) => setGrantSite(e.target.value)}
            >
              {sites.map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </Label>
          <button
            disabled={busy}
            onClick={() =>
              void work(async () => {
                await apiRequest(`${base}/access/grants/${employee}`, {
                  method: "PUT",
                  body: { subsidiary: grantSite, enabled: true },
                });
                setMessage("Access granted.");
              })
            }
          >
            Grant access
          </button>
          {grants.map((g: Row) => (
            <p key={g.employee_id + g.subsidiary}>
              {g.full_name} · {g.subsidiary}{" "}
              <button
                onClick={() =>
                  void work(async () => {
                    await apiRequest(`${base}/access/grants/${g.employee_id}`, {
                      method: "PUT",
                      body: { subsidiary: g.subsidiary, enabled: false },
                    });
                  })
                }
              >
                Revoke access
              </button>
            </p>
          ))}
        </section>
      )}
    </div>
  );
}
