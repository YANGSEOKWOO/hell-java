# 빌드 컨텍스트는 03-alarm-system/ 입니다.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
RUN ./gradlew :worker:bootJar --no-daemon

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /workspace/worker/build/libs/*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
