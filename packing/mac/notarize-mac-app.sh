#!/usr/bin/env bash
# ==============================================================================
# BoviniShell macOS Hardened Runtime 代码签名与苹果官方公证流水线脚本
# (Apple Notarization & Stapling Pipeline via xcrun notarytool & stapler)
# ==============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"

ENTITLEMENTS="${SCRIPT_DIR}/entitlements.plist"
APP_PATH="${1:-}"
SIGN_IDENTITY="${2:-${DEVELOPER_ID_APPLICATION:-}}"
KEYCHAIN_PROFILE="${3:-${NOTARY_KEYCHAIN_PROFILE:-}}"

if [[ -z "${APP_PATH}" ]]; then
    echo "用法: $0 <path-to-app-or-dmg> [Developer-ID-Identity] [Keychain-Profile]"
    exit 1
fi

echo "============================================================"
echo " 正在对 BoviniShell 执行 macOS Hardened Runtime 签名与公证"
echo " 目标: ${APP_PATH}"
echo " 签名证书: ${SIGN_IDENTITY:-未指定（跳过签名）}"
echo "============================================================"

# 1. 深度签名 Hardened Runtime
if [[ -n "${SIGN_IDENTITY}" ]]; then
    echo "[1/3] 执行 Hardened Runtime 深度代码签名..."
    codesign \
        --force \
        --deep \
        --options runtime \
        --entitlements "${ENTITLEMENTS}" \
        --sign "${SIGN_IDENTITY}" \
        --timestamp \
        "${APP_PATH}"

    echo "验证签名结果:"
    codesign --verify --verbose=2 "${APP_PATH}"
    spctl --assess --type execute --verbose "${APP_PATH}" || true
else
    echo "[1/3] 未提供签名凭据，跳过代码签名步骤"
fi

# 2. 提交苹果官方公证服务
if [[ -n "${KEYCHAIN_PROFILE}" ]]; then
    echo "[2/3] 提交 Apple Notary Service 执行自动化安全审计与公证..."

    # 若为 .app 则先打包为暂存 zip 供公证
    SUBMIT_TARGET="${APP_PATH}"
    TEMP_ZIP=""
    if [[ -d "${APP_PATH}" && "${APP_PATH}" == *.app ]]; then
        TEMP_ZIP="/tmp/BoviniShell-notarize-$$.zip"
        /usr/bin/ditto -c -k --keepParent "${APP_PATH}" "${TEMP_ZIP}"
        SUBMIT_TARGET="${TEMP_ZIP}"
    fi

    xcrun notarytool submit "${SUBMIT_TARGET}" \
        --keychain-profile "${KEYCHAIN_PROFILE}" \
        --wait

    if [[ -n "${TEMP_ZIP}" && -f "${TEMP_ZIP}" ]]; then
        rm -f "${TEMP_ZIP}"
    fi

    # 3. 将公证凭据票据装订到产物中 (Stapling)
    echo "[3/3] 装订苹果公证票据 (Stapling)..."
    xcrun stapler staple "${APP_PATH}"
    xcrun stapler validate "${APP_PATH}"

    echo "============================================================"
    echo " 苹果官方公证与票据装订全部成功！"
    echo "============================================================"
else
    echo "[2/3] 未指定公证配置 (KEYCHAIN_PROFILE)，跳过 Apple Notary Service 提交"
fi
