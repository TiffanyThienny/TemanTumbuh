import type { NextConfig } from "next";

// cacheComponents is intentionally left off: nearly every page in this app is
// private (per-user, cookie-authenticated) data and must never be cached.
const nextConfig: NextConfig = {
  poweredByHeader: false,
  // The on-screen "N" dev indicator is hidden; compile and runtime errors still show.
  devIndicators: false,
  experimental: {
    agentUpgrade: "security",
  },
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async headers() {
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "X-Frame-Options", value: "DENY" },
        ],
      },
    ];
  },
};

export default nextConfig;
