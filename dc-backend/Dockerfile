# ---------- Build stage ----------
# Use the same Java version as in your pom.xml (<java.version>).
# For Java 21, change both "17" to "21".
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B clean package -DskipTests

# ---------- Run stage ----------
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar

# Free hosts have about 512 MB RAM, so cap the Java heap.
ENV JAVA_OPTS="-Xmx350m -Xss512k"

EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]