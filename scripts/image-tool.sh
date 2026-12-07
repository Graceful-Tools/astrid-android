#!/usr/bin/env bash
# Prints the image resizer this host has — sips, magick or convert — and exits 1 when it has none
# (ADEV-674). The one place one is chosen: make-brand-variant.sh, its test and predeploy ask this.
#
# A bare `convert` is ImageMagick 6 only with its `identify` beside it, and never on Windows: there
# it is System32's FAT-to-NTFS disk converter, and ImageMagick 7 is `magick`.
# Uses only builtins, so scripts/test-make-brand-variant.sh can run it on a PATH of stubs.
if command -v sips >/dev/null; then echo sips
elif command -v magick >/dev/null; then echo magick
elif [[ "$OSTYPE" != msys* && "$OSTYPE" != cygwin* && "$OSTYPE" != win* ]] \
  && command -v convert >/dev/null && command -v identify >/dev/null; then echo convert
else exit 1
fi
