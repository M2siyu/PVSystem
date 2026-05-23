# 华为毕昇 JDK 11 + Spring Boot 后端（单文件多阶段；ARM 离线：.\scripts\export-arm64-offline.ps1）
# bisheng-base → Maven 编译 → 运行镜像（毕昇 + FFmpeg + JAR，profile=docker）

FROM oraclelinux:8 AS bisheng-base

ARG BISHENG_VERSION=11.0.23
ARG TARGETARCH

RUN dnf install -y curl tar gzip \
    && dnf clean all

RUN set -eux; \
    case "${TARGETARCH}" in \
      arm64) bs_arch=aarch64 ;; \
      amd64) bs_arch=x64 ;; \
      *) echo "unsupported TARGETARCH=${TARGETARCH}"; exit 1 ;; \
    esac; \
    url="https://mirrors.huaweicloud.com/kunpeng/archive/compiler/bisheng_jdk/bisheng-jdk-${BISHENG_VERSION}-linux-${bs_arch}.tar.gz"; \
    echo "download ${url}"; \
    curl -fsSL -o /tmp/bisheng.tar.gz "${url}"; \
    mkdir -p /usr/lib/jvm; \
    tar -xzf /tmp/bisheng.tar.gz -C /usr/lib/jvm; \
    rm -f /tmp/bisheng.tar.gz; \
    extracted="$(ls -d /usr/lib/jvm/bisheng-jdk-* | head -1)"; \
    ln -sfn "$(basename "${extracted}")" /usr/lib/jvm/bisheng-jdk-11; \
    "${extracted}/bin/java" -version

ENV JAVA_HOME=/usr/lib/jvm/bisheng-jdk-11
ENV PATH=/usr/lib/jvm/bisheng-jdk-11/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin

FROM bisheng-base AS build

RUN dnf install -y maven \
    && dnf clean all

WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

# FFmpeg/ffprobe 须与运行镜像同架构（ARM64）。
# jrottenberg/ffmpeg:4.4-alpine 无 linux/arm64；OL8 EPEL 亦无 aarch64 包，故下载同架构静态构建。
FROM bisheng-base

ARG TARGETARCH

RUN dnf install -y curl xz tar \
    && dnf clean all \
    && set -eux; \
    case "${TARGETARCH}" in \
      arm64) ff_arch=arm64 ;; \
      amd64) ff_arch=amd64 ;; \
      *) echo "unsupported TARGETARCH=${TARGETARCH}"; exit 1 ;; \
    esac; \
    url="https://johnvansickle.com/ffmpeg/releases/ffmpeg-release-${ff_arch}-static.tar.xz"; \
    echo "download ${url}"; \
    curl -fsSL -o /tmp/ffmpeg.tar.xz "${url}"; \
    mkdir -p /tmp/ffmpeg-static; \
    tar -xJf /tmp/ffmpeg.tar.xz -C /tmp/ffmpeg-static --strip-components=1; \
    install -m 755 /tmp/ffmpeg-static/ffmpeg /tmp/ffmpeg-static/ffprobe /usr/bin/; \
    rm -rf /tmp/ffmpeg.tar.xz /tmp/ffmpeg-static; \
    /usr/bin/ffmpeg -version; \
    /usr/bin/ffprobe -version

ENV PATH="/usr/bin:${JAVA_HOME}/bin:${PATH}"

WORKDIR /app
COPY --from=build /build/target/pv-system-*.jar /app/app.jar

ENV SPRING_PROFILES_ACTIVE=docker
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
