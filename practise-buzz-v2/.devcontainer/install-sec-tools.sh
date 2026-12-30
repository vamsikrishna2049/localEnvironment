#!/usr/bin/env bash
set -euo pipefail

CHECKOV_VERSION="3.2.350"
YQ_VERSION="4.44.6"
TRIVY_VERSION="0.58.2"
SYFT_VERSION="1.18.1"
COSIGN_VERSION="2.4.1"

sudo apt-get update && sudo apt-get install -y jq python3-pip curl unzip postgresql-client
pip3 install --break-system-packages "checkov==${CHECKOV_VERSION}"

TMPDIR="$(mktemp -d)"
trap 'rm -rf "$TMPDIR"' EXIT
cd "$TMPDIR"

# yq (pinned + checksum verified)
YQ_URL="https://github.com/mikefarah/yq/releases/download/v${YQ_VERSION}"
curl -sSfLO "${YQ_URL}/yq_linux_amd64"
curl -sSfLO "${YQ_URL}/checksums"
grep " yq_linux_amd64$" checksums | awk '{print $1 "  yq_linux_amd64"}' | sha256sum -c -
sudo install -m 0755 yq_linux_amd64 /usr/local/bin/yq

# Trivy (pinned + checksum verified)
TRIVY_URL="https://github.com/aquasecurity/trivy/releases/download/v${TRIVY_VERSION}"
TRIVY_ARCHIVE="trivy_${TRIVY_VERSION}_Linux-64bit.tar.gz"
curl -sSfLO "${TRIVY_URL}/${TRIVY_ARCHIVE}"
curl -sSfLO "${TRIVY_URL}/trivy_${TRIVY_VERSION}_checksums.txt"
grep "  ${TRIVY_ARCHIVE}$" "trivy_${TRIVY_VERSION}_checksums.txt" | sha256sum -c -
sudo tar -xzf "${TRIVY_ARCHIVE}" -C /usr/local/bin trivy

# Syft (pinned + checksum verified)
SYFT_URL="https://github.com/anchore/syft/releases/download/v${SYFT_VERSION}"
SYFT_ARCHIVE="syft_${SYFT_VERSION}_linux_amd64.tar.gz"
curl -sSfLO "${SYFT_URL}/${SYFT_ARCHIVE}"
curl -sSfLO "${SYFT_URL}/syft_${SYFT_VERSION}_checksums.txt"
grep "  ${SYFT_ARCHIVE}$" "syft_${SYFT_VERSION}_checksums.txt" | sha256sum -c -
sudo tar -xzf "${SYFT_ARCHIVE}" -C /usr/local/bin syft

# Cosign (pinned + checksum verified)
COSIGN_URL="https://github.com/sigstore/cosign/releases/download/v${COSIGN_VERSION}"
curl -sSfLO "${COSIGN_URL}/cosign-linux-amd64"
curl -sSfLO "${COSIGN_URL}/cosign_checksums.txt"
grep "  cosign-linux-amd64$" cosign_checksums.txt | sha256sum -c -
sudo install -m 0755 cosign-linux-amd64 /usr/local/bin/cosign
