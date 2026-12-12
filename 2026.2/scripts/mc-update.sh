#!/data/data/com.termux/files/usr/bin/bash
# Mobile Creator: puts the newest ZIPs of both versions into the project folders and into the GitHub repository.
# usage: bash ~/mc-update.sh "short note about the change"
set -e
DL="${MC_DL:-$HOME/storage/downloads}"
REPO="${MC_REPO:-$HOME/MobileCreator}"
P3="${MC_P3:-$DL/MCreatorMobile/MCreatorMobile59}"   # 2026.3 project folder
P2="${MC_P2:-$DL/MCreatorMobile/MCreatorMobile60}"   # 2026.2 project folder
MSG="${1:-update $(date +%Y-%m-%d)}"

newest() { ls -t "$DL"/$1 2>/dev/null | head -n1 || true; }

# makes the license files GPL-3.0-or-later (does nothing when they already are)
license() {
  d="$1"
  [ -f "$d/LICENSES/GPL-3.0.txt" ] || return 0
  if ! grep -q "SPDX-License-Identifier: GPL-3.0-or-later" "$d/LICENSE" 2>/dev/null; then
    { printf 'Mobile Creator\nSPDX-License-Identifier: GPL-3.0-or-later\nCopyright (c) 2026 Mobile Creator contributors\n\n'; cat "$d/LICENSES/GPL-3.0.txt"; } > "$d/LICENSE.new" && mv "$d/LICENSE.new" "$d/LICENSE"
  fi
  for f in README.md ASSETS_LICENSE.md THIRD_PARTY_NOTICES.md; do
    [ -f "$d/$f" ] && sed -i 's/AFL-3\.0/GPL-3.0-or-later/g; s/Academic Free License 3\.0/GNU General Public License 3.0 or later/g' "$d/$f"
  done
  rm -f "$d/scripts/fetch-afl-license.sh"
}

put() { # zip, folder...
  z="$1"; shift
  for d in "$@"; do
    mkdir -p "$d"
    unzip -qo "$z" -d "$d"
    license "$d"
    echo "  -> $d"
  done
}

Z3=$(newest 'MobileCreator-Android-Workspace-2026.3*.zip')
Z2=$(newest 'MobileCreator-Android-Workspace-2026.2*.zip')
[ -n "$Z3$Z2" ] || { echo "No ZIP found in $DL"; exit 1; }
[ -z "$Z3" ] || { echo "2026.3: $(basename "$Z3")"; put "$Z3" "$P3" "$REPO/2026.3"; }
[ -z "$Z2" ] || { echo "2026.2: $(basename "$Z2")"; put "$Z2" "$P2" "$REPO/2026.2"; }

cd "$REPO"
git add -A
if git diff --cached --quiet; then echo "Nothing changed, nothing to send."; exit 0; fi
git commit -qm "$MSG"
git push -u origin HEAD
echo "Done: $MSG"
