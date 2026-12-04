#!/usr/bin/env bash
# Pushes the D_DL project to the PUBLIC repo AMYRmo/Damavand_downloader.
#
# The repo must already exist (created by Amir in the GitHub web UI —
# neither the GitHub MCP App nor the fine-grained PAT can create repos).
# Run from anywhere; the script cds into the project dir.
#
# Uses the GitHub CLI (gh) with the account already signed in on this
# machine. If gh is not authed, run `gh auth login` first.
set -euo pipefail

PROJECT_DIR="$HOME/workspace/Damavand_downloader"
REPO="AMYRmo/Damavand_downloader"
BRANCH="main"

cd "$PROJECT_DIR"

if ! git rev-parse --git-dir >/dev/null 2>&1; then
  git init -b "$BRANCH"
fi

git add -A
git commit -m "D_DL 1.0.0: downloader app with yt-dlp engine" || echo "nothing new to commit"

if git remote get-url origin >/dev/null 2>&1; then
  git remote set-url origin "https://github.com/$REPO.git"
else
  git remote add origin "https://github.com/$REPO.git"
fi

git push -u origin "$BRANCH"

echo "Pushed to https://github.com/$REPO"
echo "Next: check the Actions tab — the android.yml workflow builds the APKs and creates draft release v1.0.0."
