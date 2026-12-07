import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { apiRequest } from "../api/client";
import {
  categories,
  playSound,
  safeDestination,
  unlockSounds,
  type Notice,
  type Preferences,
} from "./notifications";
import "./enterprise.css";
export function NotificationPage() {
  const [search, setSearch] = useState(""),
    [category, setCategory] = useState(""),
    [unread, setUnread] = useState(false),
    [page, setPage] = useState(0),
    [data, setData] = useState<{
      items: Notice[];
      total: number;
      unread: number;
    }>({ items: [], total: 0, unread: 0 }),
    [preferences, setPreferences] = useState<Preferences | null>(null),
    [error, setError] = useState(""),
    [message, setMessage] = useState(""),
    [revision, setRevision] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    void apiRequest<typeof data>(
      `/api/v1/notifications?${new URLSearchParams({ search, category, unread: String(unread), page: String(page) })}`,
      { signal: controller.signal },
    )
      .then(setData)
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message);
      });
    return () => controller.abort();
  }, [search, category, unread, page, revision]);
  useEffect(() => {
    void apiRequest<Record<string, unknown>>(
      "/api/v1/notifications/preferences",
    )
      .then((p) =>
        setPreferences({
          ...p,
          disabled_categories:
            typeof p.disabled_categories === "string"
              ? JSON.parse(p.disabled_categories)
              : p.disabled_categories,
        } as Preferences),
      )
      .catch((e) => setError(e.message));
    const refresh = () => setRevision((n) => n + 1);
    window.addEventListener("notification-change", refresh);
    return () => window.removeEventListener("notification-change", refresh);
  }, []);
  async function read(id?: string) {
    try {
      await apiRequest(
        id
          ? `/api/v1/notifications/${id}/read`
          : "/api/v1/notifications/read-all",
        { method: "POST" },
      );
      setRevision((n) => n + 1);
      window.dispatchEvent(new Event("notification-change"));
    } catch (e) {
      setError((e as Error).message);
    }
  }
  return (
    <div className="enterprise-page notification-page">
      <header className="enterprise-heading">
        <div>
          <p>YOUR WORKSPACE</p>
          <h1>Notification Centre</h1>
          <p>{data.unread} unread notifications</p>
        </div>
        <button className="button" onClick={() => void read()}>
          Mark all as read
        </button>
      </header>
      {error && (
        <p role="alert" className="error-banner">
          {error}
        </p>
      )}
      {message && <p role="status">{message}</p>}
      <section className="enterprise-card">
        <div className="enterprise-filters">
          <label>
            Search
            <input
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(0);
              }}
            />
          </label>
          <label>
            Category
            <select
              value={category}
              onChange={(e) => {
                setCategory(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All categories</option>
              {categories.map((c) => (
                <option key={c}>{c}</option>
              ))}
            </select>
          </label>
          <label>
            <input
              type="checkbox"
              checked={unread}
              onChange={(e) => {
                setUnread(e.target.checked);
                setPage(0);
              }}
            />
            Unread only
          </label>
        </div>
        {data.items.map((item) => (
          <article
            className={`enterprise-notice ${item.read_at ? "" : "is-unread"}`}
            key={item.id}
          >
            <small>
              {item.type} · {item.priority} ·{" "}
              <time>{new Date(item.created_at).toLocaleString()}</time>
            </small>
            <h2>
              <Link to={safeDestination(item.destination)}>{item.title}</Link>
            </h2>
            <p>{item.message}</p>
            {!item.read_at && (
              <button onClick={() => void read(item.id)}>Mark as read</button>
            )}
          </article>
        ))}
        {!data.items.length && <p>No notifications match these filters.</p>}
        <div className="enterprise-actions">
          <button disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            Previous
          </button>
          <span>
            Page {page + 1} · {data.total} notifications
          </span>
          <button
            disabled={(page + 1) * 25 >= data.total}
            onClick={() => setPage((p) => p + 1)}
          >
            Next
          </button>
        </div>
      </section>
      {preferences && (
        <section className="enterprise-card">
          <h2>Notification preferences</h2>
          <p>
            Sounds start only after you interact with this page. Your
            preferences follow your account.
          </p>
          <label>
            <input
              type="checkbox"
              checked={preferences.sound}
              onChange={(e) => {
                unlockSounds();
                setPreferences({ ...preferences, sound: e.target.checked });
              }}
            />
            Enable sounds
          </label>
          <label>
            Volume
            <input
              type="range"
              min="0"
              max="1"
              step=".05"
              value={preferences.volume}
              onChange={(e) =>
                setPreferences({
                  ...preferences,
                  volume: Number(e.target.value),
                })
              }
            />
          </label>
          <div className="enterprise-actions">
            {["GENERAL", "RECRUITMENT", "APPROVAL", "ALERT"].map((type) => (
              <button
                key={type}
                onClick={() => {
                  unlockSounds();
                  playSound(type, preferences.volume);
                }}
              >
                Preview {type.toLowerCase()}
              </button>
            ))}
          </div>
          <label>
            <input
              type="checkbox"
              checked={preferences.desktop}
              onChange={async (e) => {
                if (e.target.checked) {
                  if (!("Notification" in window)) {
                    setError(
                      "Desktop notifications are not available in this browser.",
                    );
                    return;
                  }
                  const permission = await Notification.requestPermission();
                  setPreferences({
                    ...preferences,
                    desktop: permission === "granted",
                  });
                } else setPreferences({ ...preferences, desktop: false });
              }}
            />
            Desktop notifications
          </label>
          <label>
            <input
              type="checkbox"
              checked={preferences.email}
              onChange={(e) =>
                setPreferences({ ...preferences, email: e.target.checked })
              }
            />
            Optional email notifications
          </label>
          <label>
            <input
              type="checkbox"
              checked={preferences.mute_nonessential}
              onChange={(e) =>
                setPreferences({
                  ...preferences,
                  mute_nonessential: e.target.checked,
                })
              }
            />
            Mute non-essential notifications
          </label>
          <fieldset>
            <legend>Notify me about</legend>
            {categories.map((c) => (
              <label key={c}>
                <input
                  type="checkbox"
                  checked={!preferences.disabled_categories.includes(c)}
                  onChange={(e) =>
                    setPreferences({
                      ...preferences,
                      disabled_categories: e.target.checked
                        ? preferences.disabled_categories.filter((x) => x !== c)
                        : [...preferences.disabled_categories, c],
                    })
                  }
                />
                {c}
              </label>
            ))}
          </fieldset>
          <button
            className="button button-primary"
            onClick={async () => {
              try {
                await apiRequest("/api/v1/notifications/preferences", {
                  method: "PUT",
                  body: preferences,
                });
                setMessage("Notification preferences saved.");
                try{localStorage.setItem('adesa-notification-preferences-changed',String(Date.now()));}catch{/* Cross-tab sync is optional when storage is blocked. */}
                window.dispatchEvent(new Event("notification-change"));
              } catch (e) {
                setError((e as Error).message);
              }
            }}
          >
            Save preferences
          </button>
        </section>
      )}
    </div>
  );
}
