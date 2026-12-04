#!/usr/bin/env zsh

# Bumps the project version, patches the changelog, commits, tags, and asks before pushing.
# Usage: ./bumpVersion.sh <version>   (e.g. ./bumpVersion.sh 1.12.0)

set -euo pipefail

cd "${0:A:h}"

if [[ $# -ne 1 ]]; then
    echo "Usage: $0 <version>" >&2
    exit 1
fi

VERSION="${1#v}"
TAG="v$VERSION"
BUILD_FILE="build.gradle.kts"
CHANGELOG_FILE="CHANGELOG.md"
REMOTE="origin"

if ! [[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Error: '$VERSION' is not a valid version (expected X.Y.Z)" >&2
    exit 1
fi

if [[ -n "$(git status --porcelain)" ]]; then
    echo "Error: working tree is not clean, commit or stash your changes first" >&2
    exit 1
fi

if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
    echo "Error: tag $TAG already exists" >&2
    exit 1
fi

BRANCH="$(git rev-parse --abbrev-ref HEAD)"
CURRENT_VERSION="$(sed -n 's/^val currentVersion = "\(.*\)"$/\1/p' "$BUILD_FILE")"
if [[ -z "$CURRENT_VERSION" ]]; then
    echo "Error: could not find currentVersion in $BUILD_FILE" >&2
    exit 1
fi
if [[ "$CURRENT_VERSION" == "$VERSION" ]]; then
    echo "Error: version is already $VERSION" >&2
    exit 1
fi

echo "==> Bumping version $CURRENT_VERSION -> $VERSION"
# Portable in-place edit (BSD and GNU sed)
sed -i.bak "s/^val currentVersion = \".*\"$/val currentVersion = \"$VERSION\"/" "$BUILD_FILE"
rm -f "$BUILD_FILE.bak"

echo "==> Patching changelog"
./gradlew --quiet patchChangelog

echo "==> Committing and tagging"
git add "$BUILD_FILE" "$CHANGELOG_FILE"
git commit --quiet -m "chore: Bump version"
git tag "$TAG"

echo
echo "==> Changes to be pushed to $REMOTE/$BRANCH:"
echo
git --no-pager log --oneline "$REMOTE/$BRANCH..HEAD" 2>/dev/null || git --no-pager log --oneline -1
echo
git --no-pager show --stat --patch HEAD
echo
echo "Tag: $TAG -> $(git rev-parse --short HEAD)"
echo

read -r "answer?Push $BRANCH and $TAG to $REMOTE? [y/N] "
if [[ "$answer" =~ ^[Yy]$ ]]; then
    git push "$REMOTE" "$BRANCH"
    git push "$REMOTE" "$TAG"
    echo "==> Pushed $BRANCH and $TAG"
else
    echo "Not pushed. To undo the bump locally:"
    echo "  git tag -d $TAG && git reset --hard HEAD~1"
    echo "To push later:"
    echo "  git push $REMOTE $BRANCH && git push $REMOTE $TAG"
fi
