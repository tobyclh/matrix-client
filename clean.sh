#!/bin/bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
for project in matrix-rust-sdk matrix-rust-rtc; do
    (
        cd -- "$project"
        if [[ -L target ]]; then
            target_dir=$(realpath -m -- target)
            if [[ "$target_dir" == /mnt/data/* ]]; then
                mountpoint -q /mnt/data
            fi
            cargo clean --target-dir "$target_dir"
            mkdir -p -- "$target_dir"
        else
            cargo clean
        fi
    )
done

./gradlew clean
