FROM quay.io/keycloak/keycloak:26.0.0 AS builder

ENV KC_DB=postgres
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.0.0

COPY --from=builder /opt/keycloak/ /opt/keycloak/

ENV JAVA_OPTS="-Xmx512m -XX:MaxRAMPercentage=60"
ENV KC_CACHE=local

ENTRYPOINT ["/opt/keycloak/bin/kc.sh", "start", "--optimized", "--http-port=8080", "--proxy-headers=xforwarded"]