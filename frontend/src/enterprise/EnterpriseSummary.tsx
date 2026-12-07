import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "../auth/AuthProvider";
import { apiRequest } from "../api/client";
import {
  contractStatus,
  lagosToday,
  type Register,
} from "../pages/media/mediaRegister";
import "./enterprise.css";
type Card = { label: string; value: number; path: string };
type Row = Record<string, any>;
/** Uses the existing module APIs, so each source retains its current authorization rules. */
export function EnterpriseSummary() {
  const { user } = useAuth();
  const [cards, setCards] = useState<Card[]>([]);
  useEffect(() => {
    if (!user || user.mustChangePassword) return;
    let active = true;
    const controller = new AbortController();
    const get = <T,>(path: string) =>
      apiRequest<T>(path, { signal: controller.signal });
    const load = async () => {
      const next: Card[] = [];
      await Promise.allSettled([
        (async () => {
          const inbox = await get<{ unread: number }>("/api/v1/notifications");
          next.push({
            label: "Unread notifications",
            value: inbox.unread,
            path: "/notifications",
          });
        })(),
        (async () => {
          const access = await get<{ allowed: boolean }>(
            "/api/v1/recruitment/access",
          );
          if (!access.allowed) return;
          const [vacancies, applications] = await Promise.all([
            get<Row[]>("/api/v1/recruitment/vacancies"),
            get<{ total: number }>(
              "/api/v1/recruitment/applications?status=RECEIVED",
            ),
          ]);
          const now = Date.now();
          next.push(
            {
              label: "Active vacancies",
              value: vacancies.filter(
                (v) =>
                  v.status === "PUBLISHED" &&
                  Date.parse(v.opens_at) <= now &&
                  Date.parse(v.closes_at) > now,
              ).length,
              path: "/recruitment",
            },
            {
              label: "New applications",
              value: applications.total,
              path: "/recruitment",
            },
          );
        })(),
        (async () => {
          const payment = await get<{ payments: Row[] }>(
            "/api/v1/recurring-payments",
          );
          next.push({
            label: "Upcoming recurring payments",
            value: payment.payments.filter((p) => p.enabled).length,
            path: "/recurring-payments",
          });
        })(),
        (async () => {
          if (!["ADMIN", "HR", "IT_ADMIN"].includes(user.role)) return;
          const assets = await get<{ pendingAssetRequests: number }>(
            "/api/v1/assets/dashboard",
          );
          next.push({
            label: "Pending asset requests",
            value: assets.pendingAssetRequests,
            path: "/assets",
          });
        })(),
        (async () => {
          const access = await get<{ allowed: boolean }>(
            "/api/v1/media/access",
          );
          if (!access.allowed) return;
          const register = await get<Register>("/api/v1/media/register");
          next.push({
            label: "Expiring board contracts",
            value: register.contracts.filter(
              (c) => contractStatus(c, lagosToday()) === "EXPIRING",
            ).length,
            path: "/media/boards",
          });
        })(),
      ]);
      if (active) setCards(next.sort((a, b) => a.label.localeCompare(b.label)));
    };
    void load();
    const timer = setInterval(() => void load(), 30000);
    window.addEventListener("recruitment-change", load);
    window.addEventListener("notification-change", load);
    return () => {
      active = false;
      controller.abort();
      clearInterval(timer);
      window.removeEventListener("recruitment-change", load);
      window.removeEventListener("notification-change", load);
    };
  }, [user?.id, user?.mustChangePassword, user?.role]);
  if (!cards.length) return null;
  return (
    <section aria-label="Enterprise overview" className="enterprise-overview">
      <h2>Your Home overview</h2>
      <div className="enterprise-summary">
        {cards.map((card) => (
          <Link to={card.path} key={card.label}>
            <strong>{card.value}</strong>
            <span>{card.label}</span>
          </Link>
        ))}
      </div>
    </section>
  );
}
