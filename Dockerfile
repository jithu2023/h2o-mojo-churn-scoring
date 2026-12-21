# ---- build: compile, run the test suite (incl. MOJO parity check), package ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY service/pom.xml service/pom.xml
RUN mvn -B -q -f service/pom.xml dependency:go-offline
COPY service/src service/src
COPY model/churn_model.zip model/churn_model.zip
RUN mvn -B -q -f service/pom.xml package

# ---- runtime: JRE only, non-root ----
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 scorer
COPY --from=build /build/service/target/churn-scoring-service-*.jar app.jar
COPY model/churn_model.zip model/churn_model.zip

ENV MODEL_PATH=/app/model/churn_model.zip \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseG1GC"
USER 10001
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
