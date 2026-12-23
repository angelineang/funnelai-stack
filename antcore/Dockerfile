FROM maven:3.8-eclipse-temurin-8 AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package \
 && find target -maxdepth 1 -type f -name '*.jar' ! -name '*.original' -exec cp {} /tmp/app.jar \;
FROM eclipse-temurin:8-jre
WORKDIR /app
RUN mkdir -p /data/knowledge-files
COPY --from=build /tmp/app.jar app.jar
EXPOSE 8080
ENV TZ=Asia/Kuala_Lumpur
ENTRYPOINT ["java","-Duser.timezone=Asia/Kuala_Lumpur","-jar","/app/app.jar"]
