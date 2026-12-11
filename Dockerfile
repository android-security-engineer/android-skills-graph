FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY pom.xml .
COPY graph-model/pom.xml graph-model/pom.xml
COPY graph-store/pom.xml graph-store/pom.xml
COPY skill-importer/pom.xml skill-importer/pom.xml
COPY web-server/pom.xml web-server/pom.xml
RUN mvn dependency:go-offline -B
COPY . .
RUN mvn package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/web-server/target/*.jar app.jar
EXPOSE 43230
# All base services run on the Kubernetes cluster (see deploy/k8s/*.yaml + k8s-service.txt).
# Neo4j here is the android-skills-graph DEDICATED instance (independent K8s namespace/PVC/NodePort),
# physically isolated from the shared instance other projects reuse. Defaults match web-server
# application.yml; override at runtime via env for your deployment.
ENV NEO4J_URI=bolt://local-server-001:30788
ENV NEO4J_USER=neo4j
ENV NEO4J_PASSWORD=e57456d03b1197695493d566002bdc56
ENV PGSQL_URI=jdbc:postgresql://local-server-001:30432/skillsgraph
ENV PGSQL_USER=root
ENV PGSQL_PASSWORD=nopasswd
ENV REDIS_HOST=local-server-002
ENV REDIS_PORT=30379
ENV APP_SEED_ENABLED=true
ENV SKILLSGRAPH_DEFAULT_PROJECT_ID=android-knowledge-graph
ENTRYPOINT ["java", "-jar", "app.jar"]
