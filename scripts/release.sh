#!/usr/bin/env bash
# 身语发布脚本：改版本号 → 构建签名 APK → 提交 → 推送 → 打标签 → 创建 GitHub Release
#
# 用法:
#   bash scripts/release.sh <版本号> [发布说明文件]
#   例: bash scripts/release.sh 0.5.21
#
# 可选环境变量:
#   GRADLE_BIN         Gradle 可执行文件
#   GRADLE_USER_HOME   Gradle 缓存目录
#   JAVA_HOME          构建用 JDK 17
#   ANDROID_SDK        Android SDK 路径
#   GH_BIN             gh 可执行文件
#   NET_PROXY          直连失败时使用的代理，默认 http://127.0.0.1:12348
#   SKIP_SIGN_CHECK=1  跳过签名证书指纹校验（不推荐）

set -euo pipefail

SCRIPT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
ROOT=$(cd "$SCRIPT_DIR/.." && pwd)
cd "$ROOT"

VERSION=${1:-}
NOTES_INPUT=${2:-}
JAVA_HOME=${JAVA_HOME:-}
GRADLE_USER_HOME=${GRADLE_USER_HOME:-}
ANDROID_SDK=${ANDROID_SDK:-}
GRADLE_BIN=${GRADLE_BIN:-}
GH_BIN=${GH_BIN:-}
NET_PROXY=${NET_PROXY:-http://127.0.0.1:12348}
SKIP_SIGN_CHECK=${SKIP_SIGN_CHECK:-0}

EXPECTED_CERT_SHA256=7161b354d928544c2e0513f712dfc5a0e619cf8b5b666123e6949caac0af533a
TOOLCHAIN=D:/AndroidDev/BodyMeasureToolchain

usage() {
    cat <<'EOF'
用法: bash scripts/release.sh <版本号> [发布说明文件]
  例: bash scripts/release.sh 0.5.21
      bash scripts/release.sh 0.5.21 notes.md
EOF
}

if [ -z "$VERSION" ]; then
    usage
    exit 1
fi
if ! [[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "版本号格式应为 x.y.z，例如 0.5.21"
    exit 1
fi
if [ -n "$NOTES_INPUT" ] && [ ! -f "$NOTES_INPUT" ]; then
    echo "发布说明文件不存在: $NOTES_INPUT"
    exit 1
fi

# 工具链默认值（可用环境变量覆盖）
if [ -z "$JAVA_HOME" ] && [ -d "$TOOLCHAIN/jdk/jdk-17.0.21.0.2+1" ]; then
    JAVA_HOME="$TOOLCHAIN/jdk/jdk-17.0.21.0.2+1"
fi
if [ -z "$GRADLE_USER_HOME" ] && [ -d "D:/AndroidDev/GradleHome" ]; then
    GRADLE_USER_HOME="D:/AndroidDev/GradleHome"
fi
if [ -z "$ANDROID_SDK" ] && [ -d "$TOOLCHAIN/android-sdk" ]; then
    ANDROID_SDK="$TOOLCHAIN/android-sdk"
fi
if [ -n "$JAVA_HOME" ]; then export JAVA_HOME; fi
if [ -n "$GRADLE_USER_HOME" ]; then export GRADLE_USER_HOME; fi
if [ -n "$ANDROID_SDK" ]; then
    export ANDROID_HOME="$ANDROID_SDK"
    export ANDROID_SDK_ROOT="$ANDROID_SDK"
fi
if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
else
    JAVA_BIN=java
fi

if [ -z "$GRADLE_BIN" ]; then
    if [ -x "$TOOLCHAIN/gradle/gradle-9.6.1/bin/gradle" ]; then
        GRADLE_BIN="$TOOLCHAIN/gradle/gradle-9.6.1/bin/gradle"
    elif [ -x ./gradlew ]; then
        GRADLE_BIN=./gradlew
    else
        echo "找不到 Gradle，请设置 GRADLE_BIN"
        exit 1
    fi
fi

if [ -z "$GH_BIN" ]; then
    if command -v gh >/dev/null 2>&1; then
        GH_BIN=gh
    elif [ -x "/c/Program Files/GitHub CLI/gh.exe" ]; then
        GH_BIN="/c/Program Files/GitHub CLI/gh.exe"
    else
        echo "找不到 GitHub CLI (gh)"
        exit 1
    fi
fi

[ -f app/build.gradle.kts ] || { echo "请在项目根目录运行"; exit 1; }
[ -f keystore.properties ] || { echo "缺少 keystore.properties，无法签名发布"; exit 1; }
STORE_FILE=$(sed -n 's/^storeFile=//p' keystore.properties | tr -d '\r' | head -n1)
if [ -z "$STORE_FILE" ] || [ ! -f "$STORE_FILE" ]; then
    echo "找不到签名文件: ${STORE_FILE:-未配置 storeFile}"
    exit 1
fi

BRANCH=$(git rev-parse --abbrev-ref HEAD)
if [ "$BRANCH" != "main" ]; then
    echo "当前分支是 $BRANCH，请在 main 上发布"
    exit 1
fi

# 网络：直连失败时自动尝试本机代理
PROXY_ARGS=()
if curl -sS -m 8 -o /dev/null https://github.com 2>/dev/null; then
    echo "GitHub 直连正常"
elif curl -sS -m 8 -x "$NET_PROXY" -o /dev/null https://github.com 2>/dev/null; then
    PROXY_ARGS=(-c "http.proxy=$NET_PROXY")
    export HTTPS_PROXY="$NET_PROXY" HTTP_PROXY="$NET_PROXY"
    echo "直连失败，使用代理 $NET_PROXY"
else
    echo "无法连接 GitHub，请检查网络或设置 NET_PROXY"
    exit 1
fi

"$GH_BIN" auth status >/dev/null 2>&1 || { echo "gh 未登录，请先运行: gh auth login"; exit 1; }

# 中文路径会让 Gradle 测试/构建异常，统一切到 ASCII 盘符
CREATED_SUBST=0
NOTES_FILE=
cleanup() {
    if [ -n "$NOTES_FILE" ] && [ -f "$NOTES_FILE" ]; then
        rm -f "$NOTES_FILE"
    fi
    if [ "$CREATED_SUBST" = "1" ]; then
        subst S: /D >/dev/null 2>&1 || true
    fi
}
trap cleanup EXIT

BUILD_DIR=/s
if [ ! -f "$BUILD_DIR/app/build.gradle.kts" ]; then
    if [ -e "$BUILD_DIR" ]; then
        echo "盘符 S: 已存在但未指向本项目，请先执行: subst S: /D"
        exit 1
    fi
    subst S: "$(cygpath -w "$ROOT")"
    CREATED_SUBST=1
    echo "已创建临时盘符 S: -> $ROOT"
fi

CURRENT_NAME=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts | head -n1)
CURRENT_CODE=$(sed -n 's/.*versionCode = \([0-9][0-9]*\).*/\1/p' app/build.gradle.kts | head -n1)
if [ -z "$CURRENT_NAME" ] || [ -z "$CURRENT_CODE" ]; then
    echo "无法从 app/build.gradle.kts 读取当前版本号"
    exit 1
fi

if [ "$VERSION" = "$CURRENT_NAME" ]; then
    echo "版本号已是 $VERSION，按重试处理"
else
    if [ "$(printf '%s\n%s\n' "$CURRENT_NAME" "$VERSION" | sort -V | tail -n1)" != "$VERSION" ]; then
        echo "新版本 $VERSION 必须大于当前版本 $CURRENT_NAME"
        exit 1
    fi
    NEW_CODE=$((CURRENT_CODE + 1))
    sed -i -E "s/versionCode = [0-9]+/versionCode = $NEW_CODE/" app/build.gradle.kts
    sed -i -E "s/versionName = \"[^\"]+\"/versionName = \"$VERSION\"/" app/build.gradle.kts
    echo "版本: $CURRENT_NAME ($CURRENT_CODE) -> $VERSION ($NEW_CODE)"
fi

SKIP_COMMIT=0
if git rev-parse -q --verify "refs/tags/v$VERSION" >/dev/null; then
    if [ "$(git rev-list -n1 "v$VERSION")" != "$(git rev-parse HEAD)" ]; then
        echo "本地标签 v$VERSION 已存在但指向其他提交，请先处理"
        exit 1
    fi
    if [ -n "$(git status --porcelain)" ]; then
        echo "标签 v$VERSION 已创建，但工作区有未提交改动，请先处理"
        exit 1
    fi
    echo "本地标签已指向当前提交，跳过提交与标签创建"
    SKIP_COMMIT=1
fi

# 远程标签：存在但 Release 缺失时继续补发，其余情况直接结束
REMOTE_TAG_SHA=""
REMOTE_TAG_LINES=$(git "${PROXY_ARGS[@]}" ls-remote --tags origin 2>/dev/null | awk -v ref="refs/tags/v$VERSION" '$2 == ref || $2 == ref "^{}"' || true)
if [ -n "$REMOTE_TAG_LINES" ]; then
    REMOTE_TAG_SHA=$(printf '%s\n' "$REMOTE_TAG_LINES" | awk '$2 ~ /\^\{\}$/ {print $1}' | head -n1)
    if [ -z "$REMOTE_TAG_SHA" ]; then
        REMOTE_TAG_SHA=$(printf '%s\n' "$REMOTE_TAG_LINES" | awk '{print $1}' | head -n1)
    fi

    if "$GH_BIN" release view "v$VERSION" >/dev/null 2>&1; then
        echo "v$VERSION 已发布，无需重复操作"
        exit 0
    fi

    if [ -n "$(git status --porcelain)" ]; then
        echo "远程标签 v$VERSION 已存在，但工作区有未提交改动，请先处理"
        exit 1
    fi
    if [ "$REMOTE_TAG_SHA" != "$(git rev-parse HEAD)" ]; then
        echo "远程标签 v$VERSION 指向其他提交，无法补发 Release"
        exit 1
    fi
    echo "远程标签已存在，将跳过标签推送并补发 Release"
fi

echo "开始构建 Release APK…"
"$GRADLE_BIN" -p /s :app:assembleRelease --no-configuration-cache

APK=/s/app/build/outputs/apk/release/app-release.apk
[ -f "$APK" ] || { echo "构建完成但未找到 $APK"; exit 1; }

if [ "$SKIP_SIGN_CHECK" != "1" ]; then
    APKSIGNER_JAR=$(ls -1 "$ANDROID_SDK"/build-tools/*/lib/apksigner.jar 2>/dev/null | sort -V | tail -n1 || true)
    if [ -z "$APKSIGNER_JAR" ]; then
        echo "找不到 apksigner.jar，请设置 ANDROID_SDK"
        exit 1
    fi
    CERT_OUT=$("$JAVA_BIN" -jar "$APKSIGNER_JAR" verify --print-certs "$APK")
    CERT_SHA256=$(printf '%s\n' "$CERT_OUT" | sed -n 's/.*SHA-256 digest:[[:space:]]*//p' | head -n1 | tr -d '\r' | tr 'A-F' 'a-f')
    if [ "$CERT_SHA256" != "$EXPECTED_CERT_SHA256" ]; then
        echo "签名证书不匹配，已停止发布"
        echo "  实际: $CERT_SHA256"
        echo "  期望: $EXPECTED_CERT_SHA256"
        exit 1
    fi
    echo "签名校验通过: $CERT_SHA256"
fi

SHA256=$(sha256sum "$APK" | awk '{print $1}')
mkdir -p dist
DIST_CN="dist/身语-$VERSION.apk"
DIST_ASCII="dist/BodyVoice-$VERSION.apk"
cp -f "$APK" "$DIST_CN"
cp -f "$APK" "$DIST_ASCII"
echo "本地出包: $DIST_CN"
echo "SHA-256: $SHA256"

if [ "$SKIP_COMMIT" = "1" ]; then
    echo "跳过提交"
else
    echo "待提交改动："
    git status --short

    git add -A
    SENSITIVE=$(git diff --cached --name-only | grep -iE '(^|/)(keystore\.properties|local\.properties)$|(^|/)keystore/|\.jks$|\.keystore$|\.apk$|\.aab$|^dist/' || true)
    if [ -n "$SENSITIVE" ]; then
        echo "检测到敏感文件，已取消提交："
        printf '%s\n' "$SENSITIVE"
        git reset >/dev/null
        exit 1
    fi

    if git diff --cached --quiet; then
        echo "没有需要提交的改动"
    else
        git commit -m "release: v$VERSION"
    fi
fi

if ! git rev-parse -q --verify "refs/tags/v$VERSION" >/dev/null; then
    git tag -a "v$VERSION" -m "身语 $VERSION"
fi

echo "推送 main 与标签…"
git "${PROXY_ARGS[@]}" push origin "$BRANCH"
if [ -z "$REMOTE_TAG_SHA" ]; then
    git "${PROXY_ARGS[@]}" push origin "v$VERSION"
else
    echo "标签已存在于远程，跳过推送"
fi

NOTES_FILE=$(mktemp)
PREV_TAG=$(git describe --tags --abbrev=0 HEAD^ 2>/dev/null || true)
{
    if [ -n "$NOTES_INPUT" ]; then
        cat "$NOTES_INPUT"
        echo
    else
        echo "## 更新内容"
        echo
        if [ -n "$PREV_TAG" ]; then
            git log "$PREV_TAG"..HEAD --pretty=format:"- %s"
        else
            git log -n 20 --pretty=format:"- %s"
        fi
        echo
    fi
    echo
    echo "## 安装说明"
    echo
    echo "- 支持 Android 8.0（API 26）及以上"
    echo "- 完全本地运行，无联网权限、无账号、无云备份"
    echo "- 使用项目发布密钥签名"
    echo
    echo "SHA-256: \`$SHA256\`"
} > "$NOTES_FILE"

if "$GH_BIN" release view "v$VERSION" >/dev/null 2>&1; then
    echo "Release v$VERSION 已存在，跳过创建"
else
    "$GH_BIN" release create "v$VERSION" "$DIST_ASCII" --title "身语 $VERSION" --notes-file "$NOTES_FILE"
fi

REPO=$("$GH_BIN" repo view --json nameWithOwner --jq .nameWithOwner 2>/dev/null || true)
echo
echo "发布完成"
if [ -n "$REPO" ]; then
    echo "  仓库:    https://github.com/$REPO"
    echo "  Release: https://github.com/$REPO/releases/tag/v$VERSION"
else
    echo "  Release: v$VERSION"
fi
echo "  APK:     $DIST_CN"
echo "  SHA-256: $SHA256"
