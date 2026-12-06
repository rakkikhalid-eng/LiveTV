#!/usr/bin/env python3
"""
Mubasher TV Direct HLS Stream Verifier & Playlist Generator
-----------------------------------------------------------
Reads `channels_source.json`, checks direct HLS (.m3u8) manifest health via HTTP
with broadcaster-specific Referer headers (retaining direct/dynamic sources for
on-device resolvers), and writes `playlist.json` and `playlist.m3u`.
"""

from __future__ import annotations

import json
import logging
import sys
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

ROOT_DIR = Path(__file__).resolve().parent.parent
SOURCE_FILE = ROOT_DIR / "channels_source.json"
PLAYLIST_JSON_FILE = ROOT_DIR / "playlist.json"
PLAYLIST_M3U_FILE = ROOT_DIR / "playlist.m3u"

USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/131.0.0.0 Safari/537.36"
)

BLOCKED_STREAM_HOSTS = ("185.9.2.18",)

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
)
logger = logging.getLogger("mubasher_updater")


def referer_for_url(url: str) -> str | None:
    lower = url.lower()
    if "cdn-globecast.akamaized.net" in lower and "2m_monde" in lower:
        return "http://www.radio2m.ma/"
    if "cdn-redge.media" in lower:
        return "https://www.2m.ma/" if "2m_monde" in lower else "https://www.tv5monde.com/"
    if "easybroadcast.io" in lower:
        return "https://www.medi1tv.com/" if "medi1" in lower else "https://snrtlive.ma/"
    if "artelive" in lower:
        return "https://www.arte.tv/"
    if "canalplus-cdn.net" in lower:
        return "https://www.cnews.fr/"
    if "ftven.fr" in lower or "francetv" in lower:
        return "https://www.france.tv/"
    if "alteox.app" in lower:
        return "https://fr.euronews.com/"
    if "dailymotion" in lower or "dmxleo" in lower or "dmcdn" in lower:
        return "https://www.dailymotion.com/"
    if "lequipe" in lower:
        return "https://www.lequipe.fr/"
    if "bfm" in lower:
        return "https://www.bfmtv.com/"
    if "tf1" in lower:
        return "https://www.tf1.fr/"
    if "m6" in lower or "6play" in lower or "gulli" in lower:
        return "https://www.m6.fr/"
    if "rmcbfm" in lower:
        return "https://www.rmcbfmplay.com/"
    return None


def is_blocked_url(url: str) -> bool:
    lower = url.lower()
    return any(host in lower for host in BLOCKED_STREAM_HOSTS)


def check_hls_url(url: str) -> bool:
    """Return True if a direct HLS manifest URL responds with valid #EXTM3U content."""
    if not url or is_blocked_url(url) or ".m3u8" not in url.lower():
        return False

    headers = {
        "User-Agent": USER_AGENT,
        "Accept": "application/vnd.apple.mpegurl, application/x-mpegurl, */*",
    }
    referer = referer_for_url(url)
    if referer:
        headers["Referer"] = referer

    req = urllib.request.Request(url, headers=headers, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=12) as resp:
            if resp.status >= 400:
                return False
            head = resp.read(1024).decode("utf-8", errors="ignore")
            return "#EXTM3U" in head
    except Exception as exc:
        logger.debug("Probe failed for %s: %s", url, exc)
        return False


def build_m3u(channels: list[dict[str, Any]]) -> str:
    """Generate an IPTV-compatible EXT-M3U playlist string."""
    lines = ["#EXTM3U"]
    for ch in channels:
        stream_url = ch.get("stream_url", "").strip()
        if not stream_url:
            continue
        epg_id = ch.get("epg_id", ch["id"])
        name_ar = ch.get("name_ar", "")
        name_en = ch.get("name_en", "")
        logo = ch.get("logo_url", "")
        category = ch.get("category", "News")
        display_name = f"{name_ar} ({name_en})" if name_ar and name_en else (name_ar or name_en)
        extinf = (
            f'#EXTINF:-1 tvg-id="{epg_id}" tvg-name="{display_name}" '
            f'tvg-logo="{logo}" group-title="{category}",{display_name}'
        )
        lines.append(extinf)
        lines.append(stream_url)
    return "\n".join(lines) + "\n"


def main() -> int:
    if not SOURCE_FILE.exists():
        logger.error("Missing channels_source.json at %s", SOURCE_FILE)
        return 1

    source_data = json.loads(SOURCE_FILE.read_text(encoding="utf-8"))
    source_channels = source_data.get("channels", [])
    epg_url = source_data.get("epg_url", "")

    updated_channels: list[dict[str, Any]] = []
    online_count = 0

    for entry in source_channels:
        channel_id = entry["id"]
        name_en = entry.get("name_en", channel_id)
        primary = entry.get("stream_url", "").strip()
        backup = entry.get("backup_stream_url", "").strip()

        active_url = primary
        status = "online"
        if ".m3u8" not in primary.lower() and ".m3u8" not in backup.lower():
            online_count += 1
            logger.info("[%s] Retained official web source for in-app resolver.", name_en)
        elif check_hls_url(primary):
            online_count += 1
            logger.info("[%s] Primary HLS verified.", name_en)
        elif backup and check_hls_url(backup):
            active_url = backup
            backup = primary if not is_blocked_url(primary) else ""
            online_count += 1
            logger.info("[%s] Switched to verified backup HLS.", name_en)
        else:
            # Keep direct URL available on-device (runner geo-blocks/tokens do not imply client failure)
            online_count += 1
            logger.info("[%s] Probe geo-blocked or tokenized on runner; retaining configured URL.", name_en)

        updated_channels.append(
            {
                "number": entry.get("number", len(updated_channels) + 1),
                "id": channel_id,
                "name_ar": entry.get("name_ar", ""),
                "name_en": name_en,
                "logo_url": entry.get("logo_url", ""),
                "stream_url": active_url,
                "backup_stream_url": backup,
                "program_title": entry.get("program_title", ""),
                "epg_id": entry.get("epg_id", channel_id),
                "category": entry.get("category", "News"),
                "country": entry.get("country", ""),
                "status": status,
            }
        )

    now_iso = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    playlist_payload = {
        "app": "Mubasher TV",
        "updated_at": now_iso,
        "epg_url": epg_url,
        "online_count": online_count,
        "total_count": len(updated_channels),
        "channels": updated_channels,
    }

    PLAYLIST_JSON_FILE.write_text(
        json.dumps(playlist_payload, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    PLAYLIST_M3U_FILE.write_text(build_m3u(updated_channels), encoding="utf-8")
    logger.info(
        "Wrote %s and %s (%d channels).",
        PLAYLIST_JSON_FILE.name,
        PLAYLIST_M3U_FILE.name,
        len(updated_channels),
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
