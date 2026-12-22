#!/usr/bin/env bash

# Publishes the output of package-perf-test.sh, expects release_name and tag_name in the environment

set -euo pipefail

REPOSITORY="rabbitmq/rabbitmq-java-tools-binaries-dev"
LATEST_NAME="rabbitmq-perf-test-latest"
KEEP_LAST_N=2

release_tags() {
  gh release list --repo "$REPOSITORY" --limit 1000 --json tagName,publishedAt \
    --jq "sort_by(.publishedAt) | reverse | .[].tagName"
}

delete_release() {
  echo "Deleting release $1"
  gh release delete "$1" --repo "$REPOSITORY" --cleanup-tag --yes
}

create_release() {
  local tag=$1 name=$2
  shift 2
  gh release create "$tag" "$@" --repo "$REPOSITORY" --target main \
    --title "$name" --notes "" --prerelease
}

TAGS=$(release_tags)

for tag in $(grep -E '^v-rabbitmq-perf-test-.*-[0-9]{8}-[0-9]{6}$' <<< "$TAGS" | tail -n +$((KEEP_LAST_N + 1)))
do
  delete_release "$tag"
done

create_release "$tag_name" "$release_name" packages/*

if grep -qx "v-$LATEST_NAME" <<< "$TAGS"
then
  delete_release "v-$LATEST_NAME"
  sleep 5
fi

create_release "v-$LATEST_NAME" "$LATEST_NAME" packages-latest/*
