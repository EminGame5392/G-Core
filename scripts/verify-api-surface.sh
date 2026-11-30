#!/bin/sh
# Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
# SPDX-License-Identifier: GPL-3.0-only

set -eu

if [ "$#" -ne 3 ] && [ "$#" -ne 4 ]; then
    echo "usage: $0 <classes-directory> <baseline-file> <javap-executable> [--write]" >&2
    exit 2
fi

classes_directory=$1
baseline_file=$2
javap_executable=$3
write_mode=${4:-}
actual_surface=${TMPDIR:-/tmp}/gcore-api-surface.$$

if [ -n "$write_mode" ] && [ "$write_mode" != "--write" ]; then
    echo "unsupported mode: $write_mode" >&2
    exit 2
fi

trap 'rm -f "$actual_surface"' EXIT HUP INT TERM

{
    echo '# Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins'
    echo '# SPDX-License-Identifier: GPL-3.0-only'
    echo
    find "$classes_directory" -type f -name '*.class' | LC_ALL=C sort | while IFS= read -r class_file; do
        relative_name=${class_file#"$classes_directory"/}
        binary_name=$(printf '%s\n' "$relative_name" | sed -e 's#/#.#g' -e 's#\.class$##')
        class_surface=$("$javap_executable" -public -s -classpath "$classes_directory" "$binary_name" \
            | sed \
                -e '/^Compiled from /d' \
                -e 's/^[[:space:]]*//' \
                -e 's/[[:space:]][[:space:]]*/ /g' \
                -e '/^$/d')
        case "$class_surface" in
            public\ *)
                echo "CLASS $binary_name"
                printf '%s\n' "$class_surface"
                ;;
        esac
    done
} > "$actual_surface"

if [ "$write_mode" = "--write" ]; then
    cp "$actual_surface" "$baseline_file"
    exit 0
fi

if ! diff -u "$baseline_file" "$actual_surface"; then
    echo "API surface differs from baseline: $baseline_file" >&2
    exit 1
fi
