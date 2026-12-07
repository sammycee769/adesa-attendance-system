import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import { RecruitmentPage } from "./RecruitmentPage";
const mocks = vi.hoisted(() => ({ api: vi.fn(), download: vi.fn() }));
vi.mock("../api/client", () => ({
  apiRequest: mocks.api,
  apiDownload: mocks.download,
}));
beforeEach(() => {
  mocks.api
    .mockReset()
    .mockImplementation((url: string) =>
      Promise.resolve(
        url.endsWith("/access")
          ? { allowed: true, administrator: true, subsidiaries: [] }
          : url.endsWith("/vacancies")
            ? []
            : url.endsWith("/grants")
              ? []
              : { items: [], total: 0 },
      ),
    );
});
it("denies ungranted accounts without loading candidate data", async () => {
  mocks.api.mockResolvedValue({ allowed: false });
  render(
    <MemoryRouter>
      <RecruitmentPage />
    </MemoryRouter>,
  );
  expect(
    await screen.findByRole("heading", { name: "Recruitment access required" }),
  ).toBeInTheDocument();
  expect(mocks.api).toHaveBeenCalledTimes(1);
});
it("provides date/time vacancy inputs and human-readable question controls", async () => {
  const user = userEvent.setup();
  render(
    <MemoryRouter>
      <RecruitmentPage />
    </MemoryRouter>,
  );
  const create = await screen.findByRole("button", { name: "Create vacancy" });
  await waitFor(() => expect(create).not.toBeDisabled());
  await user.click(create);
  expect(screen.getByLabelText("Applications open")).toHaveAttribute(
    "type",
    "datetime-local",
  );
  expect(screen.getByLabelText("Applications close")).toHaveAttribute(
    "type",
    "datetime-local",
  );
  await user.click(screen.getByRole("button", { name: "Add question" }));
  expect(screen.getByLabelText("Answer type")).toBeInTheDocument();
  expect(screen.queryByText("JSON")).not.toBeInTheDocument();
});
it("does not grant ordinary recruitment managers permission administration", async () => {
  mocks.api.mockImplementation((url: string) =>
    Promise.resolve(
      url.endsWith("/access")
        ? {
            allowed: true,
            administrator: false,
            subsidiaries: ["ADESA Energy"],
          }
        : url.endsWith("/vacancies")
          ? []
          : { items: [], total: 0 },
    ),
  );
  render(
    <MemoryRouter>
      <RecruitmentPage />
    </MemoryRouter>,
  );
  await screen.findByRole("heading", { name: "Candidate applications" });
  expect(
    screen.queryByRole("button", { name: "Access" }),
  ).not.toBeInTheDocument();
});
