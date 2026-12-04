// Latest-update feed for the mpvmx in-app update checker.
//
// The app used to call api.github.com directly with no token, and GitHub's
// unauthenticated limit (60 requests/hour per shared IP) kept emptying out —
// the user saw "Could not check for updates" on first tap (PR #55, 2026-12-04).
// This function makes the same call server-side with the GITHUB_TOKEN secret
// (authenticated limit 5,000/hour) and caches the answer for 15 minutes, so
// thousands of app users are served from ~4 GitHub calls an hour.
//
// Same pattern as website/functions/api/download-stats.js in this folder:
//  - context.env.GITHUB_TOKEN is read from the Pages project secret (never
//    committed to the repo, never sent to the client).
//  - Without the token it behaves the same, just unauthenticated.
//
// Response: { updatedAt, stable: Release|null, preview: Release|null }
//   Release = { tag_name, name, body, published_at, prerelease,
//               assets: [{ name, size, browser_download_url, content_type, digest }] }
//   stable  = first non-draft release that is not a prerelease.
//   preview = first non-draft prerelease whose tag starts "mpvmx-preview-r"
//             (same rule as Release.isPreview in the app).
// Upstream failure -> 503 { error, upstreamStatus } (never the raw token).

const GITHUB_RELEASES_URL =
  "https://api.github.com/repos/mmishad6-design/Mpvmx/releases?per_page=100";

function toRelease(release) {
  return {
    tag_name: release.tag_name,
    name: release.name || release.tag_name,
    body: release.body || "",
    published_at: release.published_at,
    prerelease: Boolean(release.prerelease),
    assets: (release.assets || []).map((asset) => ({
      name: asset.name,
      size: Number(asset.size) || 0,
      browser_download_url: asset.browser_download_url,
      content_type: asset.content_type || "application/vnd.android.package-archive",
      digest: asset.digest || null,
    })),
  };
}

export async function onRequestGet(context) {
  try {
    const headers = {
      Accept: "application/vnd.github+json",
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "mpvmx-update-check",
    };
    const token = context?.env?.GITHUB_TOKEN;
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }

    const upstream = await fetch(GITHUB_RELEASES_URL, { headers });

    if (!upstream.ok) {
      return Response.json(
        { error: "GitHub release data is temporarily unavailable", upstreamStatus: upstream.status },
        { status: 503, headers: { "Cache-Control": "no-store" } },
      );
    }

    const releases = await upstream.json();
    if (!Array.isArray(releases)) {
      return Response.json(
        { error: "Unexpected GitHub response" },
        { status: 502, headers: { "Cache-Control": "no-store" } },
      );
    }

    const live = releases.filter((release) => !release.draft);
    const stable = live.find((release) => !release.prerelease) || null;
    const preview =
      live.find(
        (release) =>
          release.prerelease &&
          typeof release.tag_name === "string" &&
          (release.tag_name.toLowerCase().startsWith("mpvmx-preview-r") ||
            release.tag_name.toLowerCase().startsWith("preview-r")),
      ) || null;

    return Response.json(
      {
        updatedAt: new Date().toISOString(),
        stable: stable ? toRelease(stable) : null,
        preview: preview ? toRelease(preview) : null,
      },
      {
        status: 200,
        headers: {
          "Cache-Control": "public, max-age=0, s-maxage=900, stale-while-revalidate=3600",
        },
      },
    );
  } catch {
    return Response.json(
      { error: "Unable to load update information" },
      { status: 503, headers: { "Cache-Control": "no-store" } },
    );
  }
}

export async function onRequest(context) {
  if (context.request.method !== "GET") {
    return Response.json(
      { error: "Method not allowed" },
      { status: 405, headers: { Allow: "GET", "Cache-Control": "no-store" } },
    );
  }
  return onRequestGet(context);
}
