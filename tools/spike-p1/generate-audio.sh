#!/usr/bin/env bash
set -euo pipefail
OUT="${1:-/tmp/podcasts-test-audio}"
mkdir -p "$OUT"
ffmpeg -y -f lavfi -i "aevalsrc='0.35*sin(2*PI*440*t)*between(t,0,5)+0.35*sin(2*PI*440*t)*between(t,15,25)':s=44100:d=30" \
  -c:a libmp3lame -b:a 128k "$OUT/silence-tone.mp3"
ffmpeg -y -f lavfi -i "sine=frequency=440:duration=10" \
  -c:a libmp3lame -b:a 128k "$OUT/tone.mp3"
echo "wrote $OUT/silence-tone.mp3 and $OUT/tone.mp3"
