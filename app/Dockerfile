# ---------- Этап 1: сборка приложения и минимальной JRE ----------
FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /build

# зависимости отдельным слоем: при правке кода они не скачиваются заново
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B package \
 && java -Djarmode=tools -jar target/sentiment-api.jar extract --layers --launcher --destination target/app

# jdeps определяет модули JDK, которые используют приложение и его библиотеки,
# jlink собирает из них урезанную JRE (≈60 МБ вместо 158 МБ у полной JRE 21)
RUN jdeps --ignore-missing-deps -q --multi-release 21 --print-module-deps \
        --class-path 'target/app/dependencies/BOOT-INF/lib/*' \
        target/classes target/app/dependencies/BOOT-INF/lib/*.jar > target/modules.txt \
 && echo "JDK modules: $(cat target/modules.txt)" \
 && jlink --add-modules "$(cat target/modules.txt),jdk.management,jdk.crypto.ec" \
        --strip-debug --no-man-pages --no-header-files --compress=zip-6 \
        --output /opt/jre

# ---------- Этап 2: рабочий образ ----------
FROM alpine:3.22
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
ENV JAVA_HOME=/opt/jre \
    PATH=/opt/jre/bin:$PATH
COPY --from=build /opt/jre /opt/jre

WORKDIR /app
# слои Spring Boot: от редко меняющихся (библиотеки) к часто меняющимся (код приложения)
COPY --from=build /build/target/app/dependencies/ ./
COPY --from=build /build/target/app/spring-boot-loader/ ./
COPY --from=build /build/target/app/application/ ./

USER 10001
EXPOSE 8080 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", \
            "org.springframework.boot.loader.launch.JarLauncher"]
