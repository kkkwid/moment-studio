FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /app
COPY backend/pom.xml ./
COPY backend/src ./src
RUN --mount=type=cache,target=/root/.m2 --mount=type=secret,id=proxy_ca \
    set -eu; \
    if [ -n "${HTTPS_PROXY:-}" ]; then \
      proxy="${HTTPS_PROXY#*://}"; proxy="${proxy%/}"; \
      printf '<settings><proxies><proxy><id>build</id><active>true</active><protocol>http</protocol><host>%s</host><port>%s</port></proxy></proxies></settings>\n' \
        "${proxy%:*}" "${proxy##*:}" > /tmp/maven-settings.xml; \
      set -- -s /tmp/maven-settings.xml; \
    else set --; fi; \
    if [ -f /run/secrets/proxy_ca ]; then \
      cp "$JAVA_HOME/lib/security/cacerts" /tmp/build-cacerts; \
      keytool -importcert -noprompt -keystore /tmp/build-cacerts -storepass changeit -alias build-proxy -file /run/secrets/proxy_ca; \
      export MAVEN_OPTS="-Djavax.net.ssl.trustStore=/tmp/build-cacerts"; \
    fi; \
    mvn "$@" -B -ntp -DskipTests package && rm -f /tmp/maven-settings.xml /tmp/build-cacerts

FROM eclipse-temurin:21-jre-noble
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg curl libheif-examples libheif-plugin-libde265 fonts-noto-cjk \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 moment && useradd --uid 10001 --gid moment --no-create-home moment \
    && install -d -o moment -g moment /var/lib/moment
WORKDIR /app
COPY --from=build /app/target/moment-studio.jar /app/studio.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/studio.jar"]
