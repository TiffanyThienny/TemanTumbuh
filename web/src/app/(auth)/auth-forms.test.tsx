import { afterEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { LoginForm, loginErrorMessage } from "./login/login-form";
import { RegisterForm, registerErrorResult } from "./register/register-form";

vi.mock("next/navigation", () => ({ useSearchParams: () => new URLSearchParams("") }));

function jsonResponse(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("LoginForm validation timing", () => {
  it("shows no errors before interaction, nor after tabbing through an untouched field", () => {
    render(<LoginForm />);
    const email = screen.getByLabelText(/^Email/);
    fireEvent.focus(email);
    fireEvent.blur(email);
    expect(email).not.toHaveAttribute("aria-invalid");
    expect(screen.queryByText(/Email (wajib|belum)/)).not.toBeInTheDocument();
  });

  it("validates on blur after editing, then re-validates on every change", () => {
    render(<LoginForm />);
    const email = screen.getByLabelText(/^Email/);
    fireEvent.change(email, { target: { value: "guru@" } });
    expect(screen.queryByText(/Email belum valid/)).not.toBeInTheDocument(); // not while typing the first time
    fireEvent.blur(email);
    expect(screen.getByText(/Email belum valid/)).toBeInTheDocument();
    expect(email).toHaveAttribute("aria-invalid", "true");
    fireEvent.change(email, { target: { value: "guru@contoh.id" } });
    expect(screen.queryByText(/Email belum valid/)).not.toBeInTheDocument();
    expect(email).not.toHaveAttribute("aria-invalid");
  });

  it("submit shows every error and does not call the server", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    render(<LoginForm />);
    fireEvent.click(screen.getByRole("button", { name: "Masuk" }));
    expect(screen.getByText("Email wajib diisi.")).toBeInTheDocument();
    expect(screen.getByText("Kata sandi wajib diisi.")).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("maps INVALID_CREDENTIALS to a friendly form-level alert and blocks a double submit", async () => {
    let finish!: (r: Response) => void;
    const fetchMock = vi.fn(() => new Promise<Response>((r) => (finish = r)));
    vi.stubGlobal("fetch", fetchMock);
    render(<LoginForm />);
    fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "guru@contoh.id" } });
    fireEvent.change(screen.getByLabelText(/^Kata sandi/), { target: { value: "salah123" } });
    const form = screen.getByRole("button", { name: "Masuk" }).closest("form")!;
    fireEvent.submit(form);
    fireEvent.submit(form); // Enter pressed twice
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(screen.getByRole("button", { name: /Memproses/ })).toHaveAttribute("aria-busy", "true");
    await act(async () => finish(jsonResponse(401, { error: { code: "INVALID_CREDENTIALS", message: "invalid credentials" } })));
    expect(screen.getByRole("alert")).toHaveTextContent("Email atau kata sandi salah.");
    expect(screen.queryByText("invalid credentials")).not.toBeInTheDocument();
  });

  it("maps server field details onto the field until it is edited", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => jsonResponse(422, { error: { code: "VALIDATION_ERROR", message: "x", details: { email: "Email tidak dikenali." } } })));
    render(<LoginForm />);
    const email = screen.getByLabelText(/^Email/);
    fireEvent.change(email, { target: { value: "guru@contoh.id" } });
    fireEvent.change(screen.getByLabelText(/^Kata sandi/), { target: { value: "abc12345" } });
    await act(async () => {
      fireEvent.submit(email.closest("form")!);
    });
    expect(screen.getByText("Email tidak dikenali.")).toBeInTheDocument();
    fireEvent.change(email, { target: { value: "lain@contoh.id" } });
    expect(screen.queryByText("Email tidak dikenali.")).not.toBeInTheDocument();
  });

  it("friendly messages for other failures", () => {
    expect(loginErrorMessage(429, "RATE_LIMITED")).toMatch(/Terlalu banyak percobaan/);
    expect(loginErrorMessage(503, "SERVICE_UNAVAILABLE")).toMatch(/Layanan sedang tidak dapat diakses/);
  });
});

describe("RegisterForm", () => {
  it("is grouped in labelled sections and shows the error summary only after submit", () => {
    render(<RegisterForm />);
    expect(screen.getByRole("group", { name: /Data diri/ })).toBeInTheDocument();
    expect(screen.getByRole("group", { name: /Keamanan akun/ })).toBeInTheDocument();
    const name = screen.getByLabelText(/^Nama lengkap/);
    fireEvent.change(name, { target: { value: "A" } });
    fireEvent.blur(name);
    expect(screen.getByText("Nama minimal 2 karakter.")).toBeInTheDocument();
    expect(screen.queryByText(/Periksa kembali \d+ isian/)).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Daftar" }));
    expect(screen.getByText(/Periksa kembali \d+ isian/)).toBeInTheDocument();
  });

  it("re-validates the confirmation when the password changes", () => {
    render(<RegisterForm />);
    fireEvent.change(screen.getByLabelText(/^Nama lengkap/), { target: { value: "Bu Sari" } });
    fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "sari@contoh.id" } });
    fireEvent.click(screen.getByRole("checkbox"));
    const pw = screen.getByLabelText(/^Kata sandi/);
    const confirm = screen.getByLabelText(/^Ulangi kata sandi/);
    fireEvent.change(pw, { target: { value: "rahasia12" } });
    fireEvent.change(confirm, { target: { value: "rahasia1" } });
    fireEvent.blur(confirm);
    expect(screen.getByText("Kata sandi tidak sama.")).toBeInTheDocument();
    fireEvent.change(pw, { target: { value: "rahasia1" } });
    expect(screen.queryByText("Kata sandi tidak sama.")).not.toBeInTheDocument();
  });

  it("shows the confirmation mismatch as soon as the confirmation is touched, even with other fields empty", () => {
    render(<RegisterForm />);
    // Name, email and terms stay empty/unchecked on purpose.
    const pw = screen.getByLabelText(/^Kata sandi/);
    const confirm = screen.getByLabelText(/^Ulangi kata sandi/);
    fireEvent.change(pw, { target: { value: "rahasia12" } });
    fireEvent.change(confirm, { target: { value: "rahasia1" } });
    expect(screen.queryByText("Kata sandi tidak sama.")).not.toBeInTheDocument(); // not while typing the first time
    fireEvent.blur(confirm);
    expect(screen.getByText("Kata sandi tidak sama.")).toBeInTheDocument();
    expect(confirm).toHaveAttribute("aria-invalid", "true");
    // Untouched fields still show nothing.
    expect(screen.queryByText("Nama minimal 2 karakter.")).not.toBeInTheDocument();
    fireEvent.change(confirm, { target: { value: "rahasia12" } });
    expect(screen.queryByText("Kata sandi tidak sama.")).not.toBeInTheDocument();
  });

  it("maps EMAIL_TAKEN to the email field", () => {
    expect(registerErrorResult(409, { code: "EMAIL_TAKEN" })).toEqual({ fields: { email: "Email sudah terdaftar. Gunakan email lain atau masuk." }, form: null });
    expect(registerErrorResult(500, undefined).form).toMatch(/Layanan sedang tidak dapat diakses/);
  });

  it("shows a live password checklist that follows the typed password and email (TT-034)", () => {
    render(<RegisterForm />);
    const list = screen.getByRole("list", { name: "Syarat kata sandi" });
    const rule = (id: string) => list.querySelector(`[data-rule="${id}"]`)!;
    expect(rule("length")).toHaveAttribute("data-ok", "false");
    expect(rule("email")).toBeNull();
    fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "sari@contoh.id" } });
    fireEvent.change(screen.getByLabelText(/^Kata sandi/), { target: { value: "Sari#12345" } });
    for (const id of ["length", "lower", "upper", "digit", "symbol"]) expect(rule(id)).toHaveAttribute("data-ok", "true");
    expect(rule("email")).toHaveAttribute("data-ok", "false");
    expect(rule("email")).toHaveTextContent("belum terpenuhi");
    const live = document.querySelector('[aria-live="polite"]')!;
    expect(live).toHaveTextContent("5 dari 6 syarat kata sandi terpenuhi.");
    fireEvent.change(screen.getByLabelText(/^Kata sandi/), { target: { value: "Guru#12345" } });
    expect(live).toHaveTextContent("Semua syarat kata sandi terpenuhi.");
  });

  it("links the checklist to the password input and states the rules once (review L-6, TT-040)", () => {
    render(<RegisterForm />);
    const pw = screen.getByLabelText(/^Kata sandi/);
    const ids = (pw.getAttribute("aria-describedby") ?? "").split(" ");
    expect(ids).toContain("password-rules");
    expect(pw).toHaveAccessibleDescription(/Syarat kata sandi.*Huruf kecil.*belum terpenuhi/);
    // No separate hint that repeats the checklist.
    expect(screen.queryByText(/Minimal 10 karakter, dengan huruf kecil/)).not.toBeInTheDocument();
  });

  it("shows the phone hint and validates an Indonesian mobile number", () => {
    render(<RegisterForm />);
    const phone = screen.getByLabelText(/^Nomor HP/);
    expect(phone).toHaveAccessibleDescription(/081234567890/);
    fireEvent.change(phone, { target: { value: "0215551234" } });
    fireEvent.blur(phone);
    expect(phone).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByText(/Nomor HP belum valid/)).toBeInTheDocument();
    fireEvent.change(phone, { target: { value: "0812 3456 7890" } });
    expect(phone).not.toHaveAttribute("aria-invalid");
  });

  it("shows the server's password and phone field errors after a 422", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () =>
        jsonResponse(422, { error: { code: "VALIDATION_ERROR", message: "x", details: { password: "Kata sandi terlalu lemah.", phone: "Nomor HP tidak valid." } } }),
      ),
    );
    render(<RegisterForm />);
    fireEvent.change(screen.getByLabelText(/^Nama lengkap/), { target: { value: "Bu Sari" } });
    fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "sari@contoh.id" } });
    fireEvent.change(screen.getByLabelText(/^Nomor HP/), { target: { value: "081234567890" } });
    fireEvent.change(screen.getByLabelText(/^Kata sandi/), { target: { value: "Guru#12345" } });
    fireEvent.change(screen.getByLabelText(/^Ulangi kata sandi/), { target: { value: "Guru#12345" } });
    fireEvent.click(screen.getByRole("button", { name: /Baca Syarat/i }));
    fireEvent.click(screen.getByRole("button", { name: /Saya Mengerti/i }));
    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    fireEvent.change(fileInput, { target: { files: [new File(["%PDF-1.4"], "ktp.pdf", { type: "application/pdf" })] } });
    fireEvent.click(screen.getByRole("checkbox"));
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: "Daftar" }));
    });
    expect(screen.getByLabelText(/^Kata sandi/)).toHaveAccessibleDescription(/Kata sandi terlalu lemah/);
    expect(screen.getByLabelText(/^Nomor HP/)).toHaveAccessibleDescription(/Nomor HP tidak valid/);
  });
});
