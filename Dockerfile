# --- Stage 1: Build using JDK 25 + Manual Maven Setup ---
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app

# Install Maven manually inside the Java 25 environment
RUN apt-get update && apt-get install -y maven

# Copy code and compile
COPY . .
RUN mvn clean verify -DskipTests

# --- Stage 2: Runtime using JDK 25 ---
FROM eclipse-temurin:25-jdk
WORKDIR /app

# Copy the compiled JAR safely from the build stage
COPY --from=build /app/target/*.jar expense-approval.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "expense-approval.jar"]
