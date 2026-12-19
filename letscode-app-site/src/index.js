const ARM64 = {
  fileName: "LetsCode-v4.4.1.apk",
  sizeBytes: 18892560,
  sha256: "510e5e8840bb2578cace31ef0ff0f9abf8c19078a7d523437e288914a6f3c6e6",
  downloadUrl: "https://github.com/geethudinoyt/letscode-app/releases/download/v4.4.1/LetsCode-v4.4.1.apk",
  minAndroid: "8.0",
};
const ARM32 = {
  fileName: "LetsCode-v4.4.1-arm32.apk",
  sizeBytes: 13333560,
  sha256: "dc41403466c26abc26cd9b190f440326e028ee3c33daa3a96d8846244c5f635f",
  downloadUrl: "https://github.com/geethudinoyt/letscode-app/releases/download/v4.4.1/LetsCode-v4.4.1-arm32.apk",
  minAndroid: "8.0",
};
const RELEASE = {
  name: "Let's Code",
  version: "4.4.1",
  build: 21,
  ...ARM64,
  variants: {
    "arm64-v8a": ARM64,
    "armeabi-v7a": ARM32,
  },
  releaseNotes: [
    "32-bit ARM support: a separate lightweight armeabi-v7a APK now runs on 32-bit Android 8+ phones, including the Samsung Galaxy M13 (SM-M135F, Exynos 850).",
    "Architecture-aware auto update: each APK downloads the variant built for its own CPU, verified with SHA-256 and installed through Android's installer.",
    "Auto update checks now use the static feed at letscode-app-site.pages.dev/release.json with a raw GitHub fallback — no Worker quota.",
    "The optional 2.5 GB offline Gemma model remains for 64-bit arm64 phones; on 32-bit phones cloud AI, AI Bridge and all built-in coaching still work.",
    "Kept from 4.4.0: in-app auto update, Home update banner, App update screen, AI Bridge connector, Help & how-to and the handcrafted dark site.",
  ],
};

const DOWNLOAD_PATHS = new Set([
  "/download",
  "/download/",
  "/download/LetsCode.apk",
  "/download/LetsCode-arm32.apk",
  "/download/LetsCode-v4.4.1.apk",
  "/download/LetsCode-v4.4.1-arm32.apk",
  "/download/LetsCode-v4.4.0.apk",
  "/download/LetsCode-v4.3.0.apk",
  "/download/LetsCode-v4.2.0.apk",
  "/download/LetsCode-v4.1.0.apk",
  "/download/LetsCode-v4.0.0.apk",
  "/download/LetsCode-v3.2.0.apk",
  "/download/LetsCode-v3.1.1.apk",
  "/download/LetsCode-v3.1.0.apk",
  "/download/LetsCode-v3.0.0.apk",
]);

function json(data, status = 200) {
  return new Response(JSON.stringify(data, null, 2), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "public, max-age=300",
      "access-control-allow-origin": "*",
    },
  });
}

function withSecurityHeaders(response, url) {
  const headers = new Headers(response.headers);
  if ((headers.get("content-type") || "").includes("text/html")) {
    headers.set(
      "content-security-policy",
      "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self'; font-src 'self'; connect-src 'self'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'",
    );
    headers.set("x-content-type-options", "nosniff");
    headers.set("referrer-policy", "strict-origin-when-cross-origin");
    headers.set("permissions-policy", "camera=(), microphone=(), geolocation=()");
    headers.set("x-frame-options", "DENY");
  }
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (DOWNLOAD_PATHS.has(url.pathname)) {
      if (request.method !== "GET" && request.method !== "HEAD") {
        return new Response("Method Not Allowed", {
          status: 405,
          headers: { allow: "GET, HEAD" },
        });
      }
      // Release APKs are hosted as GitHub Release assets (clean filename, range requests,
      // reliable bandwidth). Pick the 32-bit ARM asset for arm32 download paths.
      const wantsArm32 = url.pathname.toLowerCase().includes("arm32");
      return new Response(null, {
        status: 302,
        headers: {
          location: wantsArm32 ? RELEASE.variants["armeabi-v7a"].downloadUrl : RELEASE.downloadUrl,
          "cache-control": "no-store",
          "referrer-policy": "no-referrer",
          "x-release-version": RELEASE.version,
        },
      });
    }

    if (url.pathname === "/release.json") {
      return json({
        ...RELEASE,
        downloadEndpoint: `${url.origin}/download/LetsCode.apk`,
        generatedAt: new Date().toISOString(),
      });
    }

    if (url.pathname === "/healthz") {
      return json({ ok: true, service: "letscode-app-site", version: RELEASE.version });
    }

    if (url.pathname === "/download/LetsCode.apk/") {
      return Response.redirect(new URL("/download/LetsCode.apk", url.origin).toString(), 308);
    }

    if (url.pathname === "/app" || url.pathname === "/app/") {
      return Response.redirect(new URL("/", url.origin).toString(), 308);
    }

    const response = await env.ASSETS.fetch(request);
    return withSecurityHeaders(response, url);
  },
};
