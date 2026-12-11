FROM eclipse-temurin:8-jre-jammy

ARG IMAGE_VERSION=dev
ARG VCS_REF=unknown

LABEL org.opencontainers.image.source="https://github.com/landingbj/LinkMind" \
      org.opencontainers.image.version="${IMAGE_VERSION}" \
      org.opencontainers.image.revision="${VCS_REF}" \
      org.linkmind.updater.protocol="1"

ENV SERVER_ADDRESS=0.0.0.0 \
    SERVER_PORT=8080 \
    CONFIG_DIR=/opt/linkmind/config \
    DATA_DIR=/var/lib/linkmind/data \
    LINKMIND_MAINTENANCE_FILE=/run/linkmind-update/linkmind-maintenance.json \
    JAVA_OPTS="-Xms512m -Xmx1024m"

WORKDIR /opt/linkmind

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system linkmind \
    && useradd --system --gid linkmind --home-dir /opt/linkmind linkmind \
    && mkdir -p /opt/linkmind/config /var/lib/linkmind/data \
    && chown -R linkmind:linkmind /opt/linkmind /var/lib/linkmind/data

COPY --chown=linkmind:linkmind lagi-web/target/LinkMind.jar /opt/linkmind/LinkMind.jar
COPY --chown=linkmind:linkmind lagi-web/src/main/resources/lagi.yml /opt/linkmind/config/lagi.yml

# Existing box installations bind their live configuration below /root/LinkMind.
# Keep the runtime user compatible with those persisted host paths; the container
# only needs this access to read configuration and model assets supplied by the box.
USER root

VOLUME ["/opt/linkmind/config", "/var/lib/linkmind/data"]
EXPOSE 8080
STOPSIGNAL SIGTERM

HEALTHCHECK --interval=30s --timeout=10s --start-period=90s --retries=3 \
    CMD curl --fail --silent --show-error --max-time 8 "http://127.0.0.1:${SERVER_PORT}/health" || exit 1

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:-} -jar /opt/linkmind/LinkMind.jar \"$@\"", "--"]
