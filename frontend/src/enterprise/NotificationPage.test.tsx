import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import { NotificationPage } from "./NotificationPage";
import { NotificationBell } from "./NotificationBell";
import { safeDestination, claimNotice } from "./notifications";
const mocks = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("../api/client", () => ({ apiRequest: mocks.api }));
vi.mock("../auth/AuthProvider", () => ({
  useAuth: () => ({
    user: { id: "synthetic", role: "EMPLOYEE", mustChangePassword: false },
  }),
}));
const prefs = {
  sound: false,
  volume: 0.4,
  desktop: false,
  email: true,
  mute_nonessential: false,
  disabled_categories: "[]",
};
const notice = {
  id: "notice-a",
  type: "GENERAL",
  title: "Synthetic reminder",
  message: "An authorised record needs attention.",
  priority: "NORMAL",
  destination: "/notifications",
  created_at: "2026-11-27T08:00:00Z",
  read_at: null,
};
beforeEach(() => {
  mocks.api
    .mockReset()
    .mockImplementation((url: string) =>
      Promise.resolve(
        url.includes("preferences")
          ? prefs
          : { items: [notice], unread: 1, total: 1 },
      ),
    );
});
it("loads persistent history and defaults sound consent to off", async () => {
  render(
    <MemoryRouter>
      <NotificationPage />
    </MemoryRouter>,
  );
  expect(
    await screen.findByRole(
      "heading",
      { name: "Synthetic reminder" },
      { timeout: 5000 },
    ),
  ).toBeInTheDocument();
  expect(
    await screen.findByRole("checkbox", { name: "Enable sounds" }),
  ).not.toBeChecked();
  expect(
    screen.getByRole("checkbox", { name: "Desktop notifications" }),
  ).not.toBeChecked();
});
it("saves notification preferences through the authenticated endpoint", async () => {
  const user = userEvent.setup();
  render(
    <MemoryRouter>
      <NotificationPage />
    </MemoryRouter>,
  );
  await screen.findByRole("button", { name: "Save preferences" });
  await user.click(
    screen.getByRole("checkbox", { name: "Mute non-essential notifications" }),
  );
  await user.click(screen.getByRole("button", { name: "Save preferences" }));
  await waitFor(() =>
    expect(mocks.api).toHaveBeenCalledWith(
      "/api/v1/notifications/preferences",
      expect.objectContaining({
        method: "PUT",
        body: expect.objectContaining({
          mute_nonessential: true,
          sound: false,
        }),
      }),
    ),
  );
});
it("closes the notification dropdown and restores focus after marking all read", async () => {
  const user = userEvent.setup();
  render(
    <MemoryRouter>
      <NotificationBell />
    </MemoryRouter>,
  );
  await user.click(
    await screen.findByRole("button", { name: "Notifications, 1 unread" }),
  );
  expect(screen.getByText("Synthetic reminder")).toBeInTheDocument();
  await user.click(screen.getByRole("button", { name: "Mark all read" }));
  await waitFor(() =>
    expect(mocks.api).toHaveBeenCalledWith("/api/v1/notifications/read-all", {
      method: "POST",
    }),
  );
  await waitFor(() => expect(
    screen.queryByRole("region", { name: "Recent notifications" }),
  ).not.toBeInTheDocument());
  expect(screen.getByRole("button", { name: /Notifications,/ })).toHaveFocus();
});
it("does not render a broken inbox from an invalid response", async () => {
  mocks.api.mockResolvedValue({ allowed: false });
  render(
    <MemoryRouter>
      <NotificationBell />
    </MemoryRouter>,
  );
  await waitFor(() => expect(mocks.api).toHaveBeenCalled());
  expect(screen.queryByRole("button", { name: /Notifications,/ })).toBeNull();
});
it("notification links cannot escape to an external origin", () => {
  expect(safeDestination("https://untrusted.example")).toBe("/notifications");
  expect(safeDestination("//untrusted.example")).toBe("/notifications");
  expect(safeDestination("/\\untrusted.example")).toBe("/notifications");
  expect(safeDestination("/recruitment?application=example")).toBe(
    "/recruitment?application=example",
  );
});
it("fails silent rather than repeat sounds when cross-tab storage is unavailable", async () => {
  expect(await claimNotice("synthetic-id")).toBe(false);
});
