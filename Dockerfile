FROM eclipse-temurin:21-jdk

WORKDIR /app

ENV REDIS_DATA_DIR=/app/data

COPY src/ ./src/

RUN mkdir -p out && \
    javac -encoding UTF-8 -d out src/rediss/*.java

EXPOSE 6380

VOLUME ["/app/data"]

CMD ["java", "-cp", "out", "rediss.main"]