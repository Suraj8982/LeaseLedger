# Two stages: the first has Maven and the full JDK and builds the jar; the second has
# only a Java runtime and the jar. The final image is smaller and contains no build tools
# or source code.

FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /src
# Dependencies first, in their own layer: they change rarely, so Docker reuses this layer
# and later builds only recompile the code.
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY src src
# Tests already ran in CI before a deploy is triggered.
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:17-jre
# Never run the app as root inside the container.
RUN useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /src/target/leaseledger-backend-0.1.0.jar app.jar
USER app

# Tuned for Render's free plan: 512 MB of memory and a tenth of one CPU.
#  MaxRAMPercentage=60   size the heap from the container's limit, leaving room for
#                        non-heap memory (classes, threads, buffers)
#  UseSerialGC           the garbage collector with the least overhead, right for one CPU
#  TieredStopAtLevel=1   compile only with the quick JIT tier. Measured at 0.1 CPU with
#  CICompilerCount=1     a 512 MB limit: startup fell from 538 s to 229 s. The cost is
#                        lower peak speed, which this app never needs.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1 -XX:CICompilerCount=1"

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
