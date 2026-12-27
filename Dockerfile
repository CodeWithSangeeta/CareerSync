FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /src/backend
COPY backend/ ./
COPY web/resume.html ../web/resume.html
RUN sed -i 's/\r$//' gradlew && sh gradlew --no-daemon bootJar

FROM eclipse-temurin:17-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY backend/docker/supabase-root.crt /app/supabase-root.crt
COPY --from=build /src/backend/build/libs/careersync-backend.jar app.jar
ENV SPRING_PROFILES_ACTIVE=production
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java","-Djava.awt.headless=true","-Duser.timezone=UTC","-XX:+UseSerialGC","-XX:ActiveProcessorCount=2","-Xss512k","-Xmx256m","-jar","app.jar"]
