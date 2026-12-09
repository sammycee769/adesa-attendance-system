import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { apiRequest } from "../api/client";
import { useAuth } from "../auth/AuthProvider";
import {
  claimNotice,
  playSound,
  safeDestination,
  unlockSounds,
  type Notice,
  type Preferences,
} from "./notifications";
import "./enterprise.css";
type Inbox = { items: Notice[]; unread: number; total: number };
export function NotificationBell() {
  const { user } = useAuth();
  const [inbox, setInbox] = useState<Inbox>({ items: [], unread: 0, total: 0 });
  const [open, setOpen] = useState(false);
  const [markingAll, setMarkingAll] = useState(false);
  const [readError, setReadError] = useState("");
  const [availableFor, setAvailableFor] = useState<string | null>(null);
  const bell = useRef<HTMLButtonElement>(null);
  const seen = useRef(new Set<string>());
  useEffect(() => {
    if (!user || user.mustChangePassword) return;
    let active = true;
    let initialized = false;
    let baselineCreated = 0;
    let preferences: Preferences | null = null;
    seen.current = new Set();
    const receive = (data: Inbox) => {
      if (
        !active ||
        !Array.isArray(data.items) ||
        typeof data.unread !== "number"
      )
        return;
      const initial = !initialized;
      if(initial){baselineCreated=Math.max(0,...data.items.map(item=>Date.parse(item.created_at)||0));initialized=true;}
      setInbox(data);
      setAvailableFor(user.id);
      for (const notice of data.items) {
        if (seen.current.has(notice.id)) continue;
        seen.current.add(notice.id);
        if (
          notice.type === "RECRUITMENT" &&
          !initial && Date.parse(notice.created_at) >= baselineCreated
        )
          window.dispatchEvent(new Event("recruitment-change"));
        if (
          initial || Date.parse(notice.created_at) < baselineCreated ||
          !preferences ||
          preferences.disabled_categories.includes(notice.type) ||
          (preferences.mute_nonessential && notice.priority === "NORMAL")
        )
          continue;
        if (!preferences.sound && !preferences.desktop) continue;
        void claimNotice(notice.id).then((won) => {
          if (!won || !active || !preferences) return;
          if (preferences.sound)
            playSound(
              notice.priority !== "NORMAL" ? "ALERT" : notice.type,
              preferences.volume,
            );
          if (
            preferences.desktop &&
            "Notification" in window &&
            Notification.permission === "granted"
          )
            new Notification("ADESA HQ – Home", {
              body: notice.title,
              tag: notice.id,
            });
        });
      }
    };
    const poll = () => {
      void apiRequest<Inbox>("/api/v1/notifications")
        .then(receive)
        .catch(() => {});
    };
    void apiRequest<Record<string, unknown>>(
      "/api/v1/notifications/preferences",
    )
      .then((data) => {
        preferences = {
          ...data,
          disabled_categories:
            typeof data.disabled_categories === "string"
              ? JSON.parse(data.disabled_categories)
              : data.disabled_categories,
        } as Preferences;
      })
      .catch(() => {});
    poll();
    const timer = window.setInterval(poll, 20000);
    let events: EventSource | null = null;
    if (typeof EventSource !== "undefined") {
      events = new EventSource(
        `${(import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/$/, "")}/api/v1/notifications/stream`,
        { withCredentials: true },
      );
      events.addEventListener("inbox", (event) => {
        try {
          receive(JSON.parse((event as MessageEvent).data));
        } catch {
          /* Polling recovers malformed frames. */
        }
      });
    }
    const refresh = () => {
      poll();
      void apiRequest<Record<string, unknown>>(
        "/api/v1/notifications/preferences",
      )
        .then((data) => {
          preferences = {
            ...data,
            disabled_categories:
              typeof data.disabled_categories === "string"
                ? JSON.parse(data.disabled_categories)
                : data.disabled_categories,
          } as Preferences;
        })
        .catch(() => {});
    };
    window.addEventListener("notification-change", refresh);
    const crossTab=(event:StorageEvent)=>{if(event.key==='adesa-notification-preferences-changed')refresh();};
    window.addEventListener('storage',crossTab);
    const unlock = () => {
      try {
        unlockSounds();
      } catch {
        /* Device may not support audio. */
      }
    };
    document.addEventListener("pointerdown", unlock, { once: true });
    document.addEventListener("keydown", unlock, { once: true });
    return () => {
      active = false;
      clearInterval(timer);
      events?.close();
      window.removeEventListener("notification-change", refresh);
      window.removeEventListener("storage",crossTab);
      document.removeEventListener("pointerdown", unlock);
      document.removeEventListener("keydown", unlock);
    };
  }, [user?.id, user?.mustChangePassword]);

  async function markAllRead() {
    setMarkingAll(true);
    setReadError("");
    try {
      await apiRequest("/api/v1/notifications/read-all", { method: "POST" });
      setOpen(false);
      bell.current?.focus();
      window.dispatchEvent(new Event("notification-change"));
    } catch {
      setReadError("Couldn’t mark notifications as read. Try again.");
    } finally {
      setMarkingAll(false);
    }
  }

  if (!user || user.mustChangePassword || availableFor !== user.id) return null;
  return (
    <div
      className="notification-bell"
      onKeyDown={(event) => {
        if (event.key === "Escape") setOpen(false);
      }}
    >
      <button
        ref={bell}
        className="button button-secondary"
        aria-label={`Notifications, ${inbox.unread} unread`}
        aria-expanded={open}
        onClick={() => setOpen(!open)}
      >
        <svg
          width="20"
          height="20"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.8"
          aria-hidden="true"
        >
          <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4" />
        </svg>
        {inbox.unread > 0 && (
          <span className="notification-count">
            {inbox.unread > 99 ? "99+" : inbox.unread}
          </span>
        )}
      </button>
      {open && (
        <section
          className="notification-menu"
          aria-label="Recent notifications"
        >
          <header>
            <strong>Notifications</strong>
            <button
              disabled={markingAll}
              onClick={() => void markAllRead()}
            >
              {markingAll ? "Marking as read…" : "Mark all read"}
            </button>
          </header>
          {readError && <p role="alert" className="notification-menu-error">{readError}</p>}
          {inbox.items.slice(0, 5).map((notice) => (
            <Link
              key={notice.id}
              to={safeDestination(notice.destination)}
              onClick={() => {
                void apiRequest(`/api/v1/notifications/${notice.id}/read`, {
                  method: "POST",
                  feedback: false,
                }).then(() =>
                  window.dispatchEvent(new Event("notification-change")),
                );
                setOpen(false);
              }}
              className={notice.read_at ? "" : "is-unread"}
            >
              <small>
                {notice.type} · {notice.priority}
              </small>
              <strong>{notice.title}</strong>
              <span>{notice.message}</span>
              <time dateTime={notice.created_at}>
                {new Date(notice.created_at).toLocaleString()}
              </time>
            </Link>
          ))}
          {!inbox.items.length && <p>You’re all caught up.</p>}
          <Link to="/notifications" onClick={() => setOpen(false)}>
            View all notifications
          </Link>
        </section>
      )}
    </div>
  );
}
