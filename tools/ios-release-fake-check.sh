#!/bin/sh
# Fails when a scripted model name appears in iPhone app code outside an `#if DEBUG` block.
# Usage: sh tools/ios-release-fake-check.sh
cd "$(dirname "$0")/../ios/HighwaterList" || exit 2
hits=$(find . -name '*.swift' -print0 | xargs -0 awk '
  FNR == 1 { depth = 0; debug = 0 }
  /^[ \t]*#if/ { depth++; if ($0 ~ /#if DEBUG/ && !debug) debug = depth }
  /^[ \t]*#endif/ { if (debug == depth) debug = 0; depth-- }
  !debug && /FakeBackend|DemoScript|HybridKitTesting|Launch\.(demo|modelMissing|modelDownloading|fakeCloud|fakeModel|cloudConsent|seed)/ {
    print FILENAME ":" FNR ": " $0
  }')
if [ -n "$hits" ]; then
  echo "scripted model code outside #if DEBUG:"
  echo "$hits"
  exit 1
fi
echo "ok: no scripted model code outside #if DEBUG"
