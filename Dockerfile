FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
COPY . .
RUN ./gradlew --no-daemon :server-app:installDist

FROM eclipse-temurin:21-jre
RUN useradd --uid 10001 --no-create-home app && install -d -o app /data
COPY --from=build /src/server-app/build/install/server-app /app
USER app
ENV DATA_DIR=/data PORT=8080
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=20s \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/$PORT && printf "GET /health HTTP/1.0\r\n\r\n" >&3 && grep -q "200 OK" <&3'
ENTRYPOINT ["/app/bin/server-app"]
