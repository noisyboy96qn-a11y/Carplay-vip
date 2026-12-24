#!/usr/bin/env bash
set -euo pipefail

VERSION="1.78.2"
FILE="uBlock0_${VERSION}.firefox.signed.xpi"
URL="https://github.com/gorhill/uBlock/releases/download/${VERSION}/${FILE}"
EXPECTED_SHA256="8e2ab7a53250b3543318fe5bf98c5017333296b5d24d6070add67142818d10fe"
OUT_DIR="geckoview-poc/app/src/main/assets/extensions"
OUT_FILE="${OUT_DIR}/ublock-origin-${VERSION}.xpi"

mkdir -p "${OUT_DIR}"
tmp_file="$(mktemp)"
trap 'rm -f "${tmp_file}"' EXIT

echo "Downloading official signed uBlock Origin ${VERSION} XPI..."
curl --fail --location --retry 3 --retry-delay 2 "${URL}" --output "${tmp_file}"

echo "${EXPECTED_SHA256}  ${tmp_file}" | sha256sum --check --status
mv "${tmp_file}" "${OUT_FILE}"
trap - EXIT

echo "Verified uBlock Origin XPI:"
sha256sum "${OUT_FILE}"
echo "Packaged asset: ${OUT_FILE}"
