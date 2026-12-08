ARG DATALAND_USER_SERVICE_BASE_VERSION
FROM ghcr.io/d-fine/dataland/dataland_user_service_base:${DATALAND_USER_SERVICE_BASE_VERSION} AS builder

FROM eclipse-temurin:21.0.13.1_2-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
COPY --from=builder /app/dataland-user-service/build/libs/dataland-user-service-0.0.1-SNAPSHOT.jar /jar/dataland-user-service.jar
CMD ["java","-jar","/jar/dataland-user-service.jar"]

HEALTHCHECK --interval=30s --timeout=5s --start-period=180s --start-interval=60s --retries=6 CMD wget -nv -O- -t 1 http://localhost:8080/users/actuator/health | tee /dev/stderr | grep -q '"status":"UP"' || false
