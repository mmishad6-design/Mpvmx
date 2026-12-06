// DRAFT — proposed replacement for website/functions/api/download-stats.js
// (NOT applied yet. Prepared 2026-12-01 after finding that the download
// statistics section renders on mpvmx.vercel.app but shows
// "Waiting for GitHub…" / "Statistics are temporarily unavailable." on
// mpvmx.pages.dev, even though /api/download-stats returns 200 JSON when
// fetched directly.)
//
// What changed vs the current file:
//  - onRequestGet now takes `context` and reads context.env.GITHUB_TOKEN.
//  - When the token is set, the GitHub request is authenticated, raising
//    GitHub's rate limit from 60 requests/hour (unauthenticated, shared
//    across Cloudflare's egress IPs — the likely cause of the flaky 503s)
//    to 5,000/hour. Without the token it behaves exactly as before.
//
// What the user still has to do after this file is merged:
//  1. Create a GitHub fine-grained personal access token (read-only,
//     public repositories is enough) at github.com/settings/tokens.
//  2. Add it as a secret named GITHUB_TOKEN on the mpvmx Cloudflare Pages
//     project (Dashboard → Workers & Pages → mpvmx → Settings →
//     Environment variables → Production). The token is never committed
//     to the repo.

const GITHUB_RELEASES_URL =
  "https://api.github.com/repos/mmishad6-design/mpvMx/releases?per_page=100";

export async function onRequestGet(context) {
  try {
    const headers = {
      Accept: "application/vnd.github+json",
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "mpvmx-download-statistics",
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

    const apkReleases = releases
      .filter((release) => !release.draft)
      .map((release) => ({
        name: release.name,
        tag_name: release.tag_name,
        html_url: release.html_url,
        published_at: release.published_at,
        prerelease: Boolean(release.prerelease),
        draft: false,
        assets: (release.assets || [])
          .filter((asset) => asset.name && asset.name.toLowerCase().endsWith(".apk"))
          .map((asset) => ({
            name: asset.name,
            download_count: Number(asset.download_count) || 0,
          })),
      }))
      .filter((release) => release.assets.length > 0);

    return Response.json(
      { updatedAt: new Date().toISOString(), releases: apkReleases },
      {
        status: 200,
        headers: {
          "Cache-Control": "public, max-age=0, s-maxage=900, stale-while-revalidate=3600",
        },
      },
    );
  } catch {
    return Response.json(
      { error: "Unable to load download statistics" },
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
