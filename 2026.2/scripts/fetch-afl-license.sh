#!/bin/sh
# OPTIONAL. LICENSE already contains the official AFL-3.0 text (supplied by the project owner).
# This script only re-downloads and validates the text if you want to compare it.
set -e
curl -fsSL "https://spdx.org/licenses/AFL-3.0.txt" -o /tmp/AFL-3.0.txt
grep -q "Academic Free License" /tmp/AFL-3.0.txt && grep -q "External Deployment" /tmp/AFL-3.0.txt || { echo "download does not look like AFL-3.0"; exit 1; }
echo "Downloaded to /tmp/AFL-3.0.txt - compare with:  diff -w LICENSE /tmp/AFL-3.0.txt"
