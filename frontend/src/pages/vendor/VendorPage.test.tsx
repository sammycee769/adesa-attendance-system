import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Link, MemoryRouter } from "react-router-dom";
import { beforeEach, it, expect, vi } from "vitest";
import { VendorPage } from "./VendorPage";

function renderWithRouter() {
  return render(<MemoryRouter initialEntries={["/vendors"]}><VendorPage /></MemoryRouter>);
}
const state = vi.hoisted(() => ({
  role: "ADMIN",
  canManageVendors: false,
  request: vi.fn(),
  download: vi.fn(),
}));
vi.mock("../../auth/AuthProvider", () => ({
  useAuth: () => ({ user: { id: "admin-1", role: state.role, canManageVendors: state.canManageVendors } }),
}));
vi.mock("../../api/client", () => ({
  apiRequest: state.request,
  apiDownload: state.download,
}));
beforeEach(() => {
  state.role = "ADMIN";
  state.canManageVendors = false;
  state.request.mockReset();
  state.request.mockImplementation(async (path: string) => {
    if (path.endsWith("/overview"))
      return {
        total: 0,
        statuses: {},
        applications: [],
        subsidiaries: [{ code: "ENERGY", name: "ADESA Energy" }],
        demo: true,
      };
    if (path.endsWith("/links") || path.endsWith("/notices")) return [];
    if (path.includes("/applications/")) {
      return {
        id: path.split("/").at(-1)?.split("?")[0],
        reference: "VND-ENE-TEST", subsidiary: "ENERGY", status: "PENDING_REVIEW",
        banking_status: "NOT_PROVIDED", revision: 1, revisions: [],
        answers: { businessName: "Example Vendor" }, documents: [], notes: [],
        requests: [], possibleDuplicates: [], relatedApplications: [], history: [],
      };
    }
    return {};
  });
});
it.each(["HR", "EMPLOYEE", "COO", "FINANCE", "PROCUREMENT"])(
  "denies %s without requesting vendor data",
  (role) => {
    state.role = role;
    renderWithRouter();
    expect(screen.getByRole("alert")).toHaveTextContent("Vendor Management access is required");
    expect(state.request).not.toHaveBeenCalled();
  },
);
it("shows an administrator-only overview and secure link form", async () => {
  const user = userEvent.setup();
  renderWithRouter();
  expect(await screen.findByText("Total applications")).toBeInTheDocument();
  await user.click(screen.getByRole("button", { name: "Registration Links" }));
  expect(
    screen.getByRole("button", { name: "Generate registration link" }),
  ).toBeInTheDocument();
  expect(screen.getByLabelText("Subsidiary")).toBeInTheDocument();
  expect(screen.getByLabelText("Link type")).toHaveValue("REUSABLE");
});
it("does not show vendor bank details or document links in overview notices", async () => {
  renderWithRouter();
  await screen.findByText("Total applications");
  expect(screen.queryByText("Account number")).not.toBeInTheDocument();
  expect(
    screen.queryByRole("img", { name: /signature/i }),
  ).not.toBeInTheDocument();
});

it.each(["HR", "EMPLOYEE"])("shows vendor controls for a %s with the permission", async (role) => {
  state.role = role;
  state.canManageVendors = true;
  const user = userEvent.setup();
  renderWithRouter();
  await screen.findByText("Total applications");
  await user.click(screen.getByRole("button", { name: "Registration Links" }));
  expect(screen.getByRole("button", { name: "Generate registration link" })).toBeInTheDocument();
});

it("opens the application from a notification while Vendor Management is already open", async () => {
  const id = "00000000-0000-0000-0000-000000000123";
  const user = userEvent.setup();
  render(<MemoryRouter initialEntries={["/vendors"]}>
    <Link to={`/vendors?application=${id}`}>Vendor application submitted</Link>
    <VendorPage />
  </MemoryRouter>);
  await screen.findByText("Total applications");
  await user.click(screen.getByRole("link", { name: "Vendor application submitted" }));
  expect(await screen.findByRole("heading", { name: "Example Vendor" })).toBeInTheDocument();
  expect(state.request).toHaveBeenCalledWith(
    `/api/v1/vendor/admin/applications/${id}?revision=0`,
    expect.objectContaining({ signal: expect.any(AbortSignal) }),
  );
});
