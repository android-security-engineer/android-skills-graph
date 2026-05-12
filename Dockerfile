FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY pom.xml .
COPY graph-model/pom.xml graph-model/pom.xml
COPY parser-smali/pom.xml parser-smali/pom.xml
COPY parser-native/pom.xml parser-native/pom.xml
COPY parser-apk/pom.xml parser-apk/pom.xml
COPY cross-layer/pom.xml cross-layer/pom.xml
COPY graph-store/pom.xml graph-store/pom.xml
COPY web-server/pom.xml web-server/pom.xml
RUN mvn dependency:go-offline -B
COPY . .
RUN mvn package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/web-server/target/*.jar app.jar
EXPOSE 43230
ENV NEO4J_URI=bolt://neo4j:7687
ENV NEO4J_USER=neo4j
ENV NEO4J_PASSWORD=codegraph123
ENTRYPOINT ["java", "-jar", "app.jar"]
