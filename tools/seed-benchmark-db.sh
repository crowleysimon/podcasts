#!/usr/bin/env bash
set -euo pipefail

SERIAL="${ANDROID_SERIAL:-emulator-5554}"
PKG="com.crowleysimon.podcasts"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"

adb_() { adb -s "$SERIAL" "$@"; }

if [ ! -f "$APK" ]; then
    (cd "$ROOT" && ./gradlew :app:assembleDebug)
fi

adb_ install -r -t "$APK" >/dev/null
adb_ shell am start -W -n "$PKG/.MainActivity" >/dev/null

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
for _ in $(seq 1 15); do
    for f in podcasts.db podcasts.db-wal podcasts.db-shm; do
        adb_ exec-out run-as "$PKG" cat "databases/$f" >"$TMP/$f" 2>/dev/null || true
    done
    [ -s "$TMP/podcasts.db" ] && break
    sleep 2
done
adb_ shell am force-stop "$PKG"
if [ ! -s "$TMP/podcasts.db" ]; then
    echo "error: $PKG databases/podcasts.db not found on $SERIAL" >&2
    exit 1
fi

python3 - "$TMP/podcasts.db" <<'PY'
import sqlite3
import sys
import time

db = sys.argv[1]
now = int(time.time() * 1000)
con = sqlite3.connect(db)
cur = con.cursor()

cur.execute("DELETE FROM queue_items")
cur.execute("DELETE FROM chapters")
cur.execute("DELETE FROM episodes")
cur.execute("DELETE FROM podcasts")

podcasts = [
    ("seed-show-a", "The Daily", "The New York Times", "https://example.com/feed-a.xml"),
    ("seed-show-b", "Syntax", "TNS", "https://example.com/feed-b.xml"),
]
for pid, title, author, feed in podcasts:
    cur.execute(
        "INSERT INTO podcasts (id,title,author,descriptionHtml,imageUrl,feedUrl,siteUrl,lastFetchedAt,"
        "lastResult,etag,lastModified,errorMessage,autoDownload,autoDownloadCount,notifyNewEpisodes,"
        "skipFirstMs,skipLastMs,createdAt,updatedAt,deletedAt) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        (pid, title, author, None, None, feed, None, now, "ok", None, None, None, 0, 3, 1, 0, 0, now, now, None),
    )

episodes = []
for i in range(1, 12):
    episodes.append(
        dict(
            id=f"seed-latest-{i:02d}",
            podcastId="seed-show-a" if i % 2 else "seed-show-b",
            title=f"Latest episode {i:02d}",
            publishedAt=now - i * 3_600_000,
            firstSeenAt=now - i * 3_600_000,
            played=0,
            playbackPositionMs=0,
            lastPlayedAt=None,
        )
    )
for i in range(1, 4):
    episodes.append(
        dict(
            id=f"seed-progress-{i}",
            podcastId="seed-show-b" if i % 2 else "seed-show-a",
            title=f"In-progress episode {i}",
            publishedAt=now - (20 + i) * 3_600_000,
            firstSeenAt=now - (20 + i) * 3_600_000,
            played=0,
            playbackPositionMs=120_000 + i,
            lastPlayedAt=now - i * 600_000,
        )
    )
for e in episodes:
    cur.execute(
        "INSERT INTO episodes (id,podcastId,guid,title,descriptionHtml,link,audioUrl,audioLengthBytes,"
        "audioMimeType,durationSeconds,publishedAt,imageUrl,seasonNumber,episodeNumber,chaptersUrl,played,"
        "playedAt,playbackPositionMs,lastPlayedAt,speedOverride,downloadState,downloadPath,downloadedBytes,"
        "downloadTotalBytes,downloadError,downloadAttempts,firstSeenAt,updatedAt) VALUES (?,?,?,?,?,?,?,?,?,?,"
        "?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        (
            e["id"], e["podcastId"], e["id"], e["title"], None, None, "https://example.com/audio.mp3",
            None, "audio/mpeg", 3600, e["publishedAt"], None, None, None, None, e["played"], None,
            e["playbackPositionMs"], e["lastPlayedAt"], None, "NONE", None, 0, None, None, 0, e["firstSeenAt"],
            now,
        ),
    )

for pos, episode_id in enumerate(["seed-progress-1", "seed-progress-2", "seed-latest-01"]):
    cur.execute(
        "INSERT INTO queue_items (id,episodeId,position,addedAt) VALUES (?,?,?,?)",
        (f"seed-queue-{pos}", episode_id, pos, now),
    )

con.commit()
latest = cur.execute(
    "SELECT COUNT(*) FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE p.deletedAt IS NULL"
).fetchone()[0]
continue_n = cur.execute(
    "SELECT COUNT(*) FROM episodes e JOIN podcasts p ON p.id = e.podcastId WHERE p.deletedAt IS NULL "
    "AND e.played = 0 AND e.playbackPositionMs >= 30000 "
    "AND (e.durationSeconds IS NULL OR e.playbackPositionMs < e.durationSeconds * 1000 - 30000)"
).fetchone()[0]
queue_n = cur.execute("SELECT COUNT(*) FROM queue_items").fetchone()[0]
print(f"seeded {len(podcasts)} shows, {latest} episodes, {continue_n} in progress, {queue_n} queued")
con.close()
PY

adb_ push "$TMP/podcasts.db" /data/local/tmp/podcasts.db >/dev/null
adb_ shell run-as "$PKG" cp /data/local/tmp/podcasts.db databases/podcasts.db
adb_ shell run-as "$PKG" rm -f databases/podcasts.db-wal databases/podcasts.db-shm
adb_ shell rm -f /data/local/tmp/podcasts.db
echo "seeded $PKG on $SERIAL"
