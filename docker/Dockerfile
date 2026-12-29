FROM eclipse-temurin:21-jre-noble

# Create liquibase user
RUN groupadd --gid 1001 liquibase && \
    useradd --uid 1001 --gid liquibase --create-home --home-dir /liquibase liquibase && \
    chown liquibase:root /liquibase && \
    chmod g+rx /liquibase

# Download and install Liquibase
WORKDIR /liquibase

ARG LIQUIBASE_VERSION=5.0.5
ARG LB_SHA256=215cb40d13d7da1c03241efdb7fbb931d04eddbeeb4c02c538175cfe19607a60

# tar runs as root and keeps the archive's owners (root since 5.0.5), so hand the
# tree to liquibase or `lpm add -g` cannot write lib/. [TECHOPS-1915]
RUN wget -q -O liquibase-${LIQUIBASE_VERSION}.tar.gz "https://package.liquibase.com/downloads/dockerhub/official/liquibase-${LIQUIBASE_VERSION}.tar.gz" && \
    echo "$LB_SHA256 *liquibase-${LIQUIBASE_VERSION}.tar.gz" | sha256sum -c - && \
    tar -xzf liquibase-${LIQUIBASE_VERSION}.tar.gz && \
    rm liquibase-${LIQUIBASE_VERSION}.tar.gz && \
    chown -R liquibase:liquibase /liquibase && \
    chown liquibase:root /liquibase && \
    ln -s /liquibase/liquibase /usr/local/bin/liquibase && \
    ln -s /liquibase/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh && \
    liquibase --version

ARG LPM_VERSION=0.3.10
ARG LPM_SHA256=a8ea13a48d8c9f8654223e11ae4bbfd2b524d8a0e998226e834ed46c074bf29d
ARG LPM_SHA256_ARM=5a06deaa8883a9bff14b62d1dd0b08875d1d65c2e5892aae8e8f1f6688dd2c93

# Add metadata labels
LABEL org.opencontainers.image.description="Liquibase Container Image"
LABEL org.opencontainers.image.licenses="FSL-1.1-ALv2"
LABEL org.opencontainers.image.vendor="Liquibase"
LABEL org.opencontainers.image.version="${LIQUIBASE_VERSION}"
LABEL org.opencontainers.image.documentation="https://docs.liquibase.com"

# Download and Install lpm
# `apt-get upgrade` first: the eclipse-temurin:21-jre-noble tag is rebuilt on Adoptium's
# cadence, so it ships Ubuntu packages whose fixes are already in noble-security (5.0.4
# went out with vulnerable perl and openssl). Mirrors the alpine image. [TECHOPS-1244]
RUN apt-get update && \
    DEBIAN_FRONTEND=noninteractive apt-get -yqq upgrade && \
    apt-get -yqq install unzip --no-install-recommends && \
    rm -rf /var/lib/apt/lists/* && \
    mkdir /liquibase/bin && \
    arch="$(dpkg --print-architecture)" && \
    case "$arch" in \
    amd64)  DOWNLOAD_ARCH=""  ;; \
    arm64)  DOWNLOAD_ARCH="-arm64" && LPM_SHA256=$LPM_SHA256_ARM ;; \
    *) echo >&2 "error: unsupported architecture '$arch'" && exit 1 ;; \
    esac && wget -q -O lpm-${LPM_VERSION}-linux${DOWNLOAD_ARCH}.zip "https://github.com/liquibase/liquibase-package-manager/releases/download/v${LPM_VERSION}/lpm-${LPM_VERSION}-linux${DOWNLOAD_ARCH}.zip" && \
    echo "$LPM_SHA256 *lpm-${LPM_VERSION}-linux${DOWNLOAD_ARCH}.zip" | sha256sum -c - && \
    unzip lpm-${LPM_VERSION}-linux${DOWNLOAD_ARCH}.zip -d bin/ && \
    rm lpm-${LPM_VERSION}-linux${DOWNLOAD_ARCH}.zip && \
    apt-get purge -y --auto-remove unzip && \
    ln -s /liquibase/bin/lpm /usr/local/bin/lpm && \
    lpm --version

# Distrust the compromised eMudhra CA in the bundled JRE (CVE-2026-91403, CVE-2026-114820),
# and in the OS trust store that non-Java tools such as lpm use.
COPY distrust-emsign.sh /tmp/
RUN sh /tmp/distrust-emsign.sh "$JAVA_HOME" && \
    rm /tmp/distrust-emsign.sh && \
    sed -i -E 's#^(mozilla/(emSign_|Comodo_AAA_Services_root))#!\1#' /etc/ca-certificates.conf && \
    update-ca-certificates --fresh && \
    ! ls /etc/ssl/certs | grep -iE 'emsign|comodo_aaa'

# Set LIQUIBASE_HOME environment variable
ENV LIQUIBASE_HOME=/liquibase
# Marker which indicates this is a Liquibase docker container
ENV DOCKER_LIQUIBASE=true

COPY docker-entrypoint.sh ./
COPY liquibase.docker.properties ./

# Set user and group
USER liquibase:liquibase

ENTRYPOINT ["/liquibase/docker-entrypoint.sh"]
CMD ["--help"]
