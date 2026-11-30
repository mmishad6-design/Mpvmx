const GITHUB_RELEASES_URL =
  "https://api.github.com/repos/mmishad6-design/Mpvmx/releases?per_page=100";

export async function onRequestGet() {
  try {
    const upstream = await fetch(GITHUB_RELEASES_URL, {
      headers: {
        Accept: "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "mpvmx-download-statistics",
      },
    });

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
  return onRequestGet();
}
