FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app

COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline

COPY src ./src
COPY docs ./docs
COPY aiops-docs ./aiops-docs
COPY README.md .
COPY LICENSE .
COPY Makefile .
COPY vector-database.yml .

RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

ENV JAVA_OPTS=""
EXPOSE 9900

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
