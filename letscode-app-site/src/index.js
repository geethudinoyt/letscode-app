const RELEASE = {
  name: "Let's Code",
  version: "3.2.0",
  build: 15,
  fileName: "LetsCode-v3.2.0.apk",
  sizeBytes: 18717372,
  minAndroid: "8.0",
  sha256: "bb0a1c87d40f0f5de879ac4f2a38eeb27bc82e146ae41da65a35a0f0b9c46832",
  downloadUrl: "https://github.com/geethudinoyt/letscode-app/releases/download/v3.2.0/LetsCode-v3.2.0.apk",
};

const DOWNLOAD_PATHS = new Set([
  "/download",
  "/download/",
  "/download/LetsCode.apk",
  "/download/LetsCode-v3.2.0.apk",
  "/download/LetsCode-v3.1.1.apk",
  "/download/LetsCode-v3.1.0.apk",
  "/download/LetsCode-v3.0.0.apk",
  "/download/LetsCode-v2.9.0.apk",
  "/download/LetsCode-v2.8.0.apk",
  "/download/LetsCode-v2.7.0.apk",
  "/download/LetsCode-v2.6.0.apk",
  "/download/LetsCode-v2.5.0.apk",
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
      // The 17 MB release APK is hosted as a GitHub Release asset (clean filename, range requests,
      // reliable bandwidth). Redirecting keeps this Worker fast and free.
      return new Response(null, {
        status: 302,
        headers: {
          location: RELEASE.downloadUrl,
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
