import { afterEach, describe, expect, it } from "vitest";
import { bffAuthHeaders, clientIp } from "./client-ip";

const h = (o: Record<string, string>) => new Headers(o);

describe("client IP forwarding (review F-05)", () => {
  afterEach(() => {
    delete process.env.BFF_SHARED_SECRET;
  });

  it("takes the first X-Forwarded-For hop and rejects junk", () => {
    expect(clientIp(h({ "x-forwarded-for": "203.0.113.7, 10.0.0.1" }))).toBe("203.0.113.7");
    expect(clientIp(h({ "x-real-ip": "2001:db8::1" }))).toBe("2001:db8::1");
    expect(clientIp(h({ "x-forwarded-for": "<script>" }))).toBeNull();
    expect(clientIp(h({}))).toBeNull();
  });

  it("sends nothing without a shared secret", () => {
    expect(bffAuthHeaders(h({ "x-forwarded-for": "203.0.113.7" }))).toEqual({});
  });

  it("sends key and IP when configured", () => {
    process.env.BFF_SHARED_SECRET = "s3cret-value";
    expect(bffAuthHeaders(h({ "x-forwarded-for": "203.0.113.7" }))).toEqual({
      "X-TT-BFF-Key": "s3cret-value",
      "X-TT-Client-IP": "203.0.113.7",
    });
  });
});
