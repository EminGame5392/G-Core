#!/bin/sh
# Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
# SPDX-License-Identifier: GPL-3.0-only

set -eu

header_file=${1:-config/quality/allowed-source-headers.txt}
expected_first=$(sed -n '1p' "$header_file")
expected_second=$(sed -n '2p' "$header_file")
file_list=${TMPDIR:-/tmp}/gcore-source-headers.$$

trap 'rm -f "$file_list"' EXIT HUP INT TERM

find . \
    \( -type d \( -name .git -o -name .gradle -o -name build -o -name generated \) -prune \) \
    -o \( -type f \( -name '*.java' -o -name '*.kt' -o -name '*.kts' \) -print \) \
    | LC_ALL=C sort > "$file_list"

failed=0
while IFS= read -r source_file; do
    actual_first=$(sed -n '1p' "$source_file")
    actual_second=$(sed -n '2p' "$source_file")
    if [ "$actual_first" != "$expected_first" ] || [ "$actual_second" != "$expected_second" ]; then
        echo "missing required source header: ${source_file#./}" >&2
        failed=1
    fi
done < "$file_list"

exit "$failed"
