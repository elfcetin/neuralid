# NeuralID tek imaj: frontend (Vite) derlenir, backend jar'ının içine (classpath:/static) konur; tek servis
# hem API'yi hem sayfaları aynı adresten sunar (docs/PLAN.md, "Yayına alma"). Yerelde denemek için:
#   docker build -t neuralid .
#   docker run --rm -p 8080:8080 --env-file .env neuralid      → http://localhost:8080

# 1) Frontend
FROM node:22-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
# Ayrı API adresi gerekirse: docker build --build-arg VITE_API_BASE=https://... (varsayılan aynı adres)
ARG VITE_API_BASE=
ENV VITE_API_BASE=${VITE_API_BASE}
RUN npm run build

# 2) Backend (testler burada çalışmaz: yerel test veritabanı ister; PR öncesi ./mvnw test)
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /app/backend
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY backend/src src
COPY --from=frontend /app/frontend/dist src/main/resources/static
RUN ./mvnw -q -B -DskipTests package && cp target/backend-*.jar /app/app.jar

# 3) Çalışma imajı
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 neuralid
USER neuralid
WORKDIR /app
COPY --from=backend /app/app.jar app.jar
# Render ücretsiz plan 512 MB: belleğin %75'i yığın
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC" \
    PORT=8080
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
