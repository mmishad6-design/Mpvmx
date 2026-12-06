const GITHUB_RELEASES_URL =
  "https://api.github.com/repos/mmishad6-design/mpvMx/releases?per_page=100";

export default async function handler(req, res) {
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET");
    return res.status(405).json({ error: "Method not allowed" });
  }

  try {
    const upstream = await fetch(GITHUB_RELEASES_URL, {
      headers: {
        Accept: "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "mpvmx-download-statistics",
      },
    });

    if (!upstream.ok) {
      const retryAfter = upstream.headers.get("retry-after");
      res.setHeader("Cache-Control", "no-store");
      return res.status(503).json({
        error: "GitHub release data is temporarily unavailable",
        upstreamStatus: upstream.status,
        ...(retryAfter ? { retryAfter } : {}),
      });
    }

    const releases = await upstream.json();
    if (!Array.isArray(releases)) {
      res.setHeader("Cache-Control", "no-store");
      return res.status(502).json({ error: "Unexpected GitHub response" });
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

    // Shared Vercel CDN cache: one GitHub request per cache window, not per visitor.
    res.setHeader(
      "Cache-Control",
      "public, s-maxage=900, stale-while-revalidate=3600",
    );
    res.setHeader(
      "Vercel-CDN-Cache-Control",
      "public, s-maxage=900, stale-while-revalidate=3600",
    );

    return res.status(200).json({
      updatedAt: new Date().toISOString(),
      releases: apkReleases,
    });
  } catch {
    res.setHeader("Cache-Control", "no-store");
    return res.status(503).json({ error: "Unable to load download statistics" });
  }
}
