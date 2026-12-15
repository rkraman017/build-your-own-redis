# Mini Redis – Build Your Own Redis in Java

A lightweight Redis-inspired in-memory key-value database built from scratch using Java. This project demonstrates TCP client-server communication, data structures, authentication, key expiration, persistence, and containerization using Docker.

## Features

- **TCP Client-Server Architecture** – Communicate with the server through a socket connection.
- **Authentication** – Authenticate clients using the `AUTH` command.
- **String Operations** – Store, retrieve, and delete key-value pairs.
- **List Operations** – Support list operations such as `LPUSH`, `RPUSH`, and `LRANGE`.
- **Key Expiration** – Support expiration of keys using TTL-related functionality.
- **File-Based Persistence** – Store string, list, and expiry data in properties files.
- **Concurrent Client Handling** – Handle multiple client connections using Java threads.
- **RESP Protocol Components** – RESP parser and writer components with tests. Full server integration is still in progress.
- **Docker Support** – Build and run the server in a Docker container.
- **Docker Volume** – Preserve database files when containers are removed and recreated.
- **Docker Compose** – Start and manage the Mini Redis service using Docker Compose.

## Tech Stack

- Java 21
- Java Socket Programming
- TCP/IP
- Java Collections Framework
- Java Properties
- Docker
- Docker Compose
- IntelliJ IDEA

## Project Structure

```text
build-your-own-redis/
│
├── src/
│   └── rediss/
│       ├── main.java
│       ├── ClientHandler.java
│       ├── client.java
│       ├── RespProtocol.java
│       └── RespWriter.java
│
├── Dockerfile
├── docker-compose.yml
├── .dockerignore
├── .gitignore
└── README.md
```

*Note: Additional test and utility classes may also be present in the source directory.*

## Getting Started

### Requirements

- Java JDK 21
- IntelliJ IDEA or another Java IDE
- Docker Desktop (for container deployment)

### Run Locally

1. Clone the repository:

```bash
git clone YOUR_GITHUB_REPOSITORY_URL
```

2. Open the project in IntelliJ IDEA.

3. Compile the Java source files.

4. Run the server:

```bash
java -cp out rediss.main
```

5. Run the client from your IDE or terminal.

The server listens on port `6380`.

## Supported Commands

| Command | Description |
|---|---|
| AUTH | Authenticate a client |
| PING | Check server response |
| SET | Store a string value |
| GET | Retrieve a string value |
| DEL | Delete a key |
| EXISTS | Check whether a key exists |
| STRLEN | Get string length |
| APPEND | Append to a string |
| LPUSH | Insert elements into a list |
| RPUSH | Append elements to a list |
| LRANGE | Retrieve list elements |

*Command support should be checked against the current server implementation before release.*

## Example Usage

```text
AUTH mypassword
PING

SET name Raushan
GET name

RPUSH cities Patna Delhi Mumbai
LRANGE cities 0 -1
```

Example response:

```text
OK
PONG
OK
Raushan
3
Patna, Delhi, Mumbai
```

## Docker Deployment

Build the Docker image:

```bash
docker build -t mini-redis:1.1 .
```

Run the container:

```bash
docker run -d \
  --name mini-redis-container \
  -p 6380:6380 \
  -v mini-redis-data:/app/data \
  mini-redis:1.1
```

Check container logs:

```bash
docker logs mini-redis-container
```

## Docker Compose

Start the application:

```bash
docker compose up -d
```

Check status:

```bash
docker compose ps
```

View logs:

```bash
docker compose logs
```

Stop the application:

```bash
docker compose down
```

The named Docker volume `mini-redis-data` keeps persistent database files when the container is removed.

**Important:** Do not use `docker compose down -v` if you want to preserve the database volume.

## Persistence

The project stores database information in three files:

- `redis-data.properties`
- `redis-lists.properties`
- `redis-expiry.properties`

In Docker, these files are stored under `/app/data` using the `REDIS_DATA_DIR` environment variable and the named Docker volume.

## Current Development Status

- Java TCP server and client: Implemented
- String and list commands: Implemented
- Authentication: Implemented
- Expiration and file persistence: Implemented
- RESP parser and writer tests: Implemented
- Full RESP server integration: Pending
- Docker and Docker Compose: Tested
- Kubernetes deployment: Future enhancement

## Future Improvements

- Complete RESP protocol integration
- Improve Redis command compatibility
- Add automated integration tests
- Add monitoring and performance benchmarks
- Kubernetes deployment
- Improve configuration and security

## Learning Objectives

This project explores:

- How Redis-like databases work internally
- TCP socket programming in Java
- Client-server communication
- Data structures and concurrency
- Persistence and key expiration
- Docker containerization and volumes
- Docker Compose orchestration

## Author

**Raushan Kumar**

Java Developer | MCA Student

---

*This is an educational Redis-inspired project built to understand database internals and distributed systems concepts. It is not a replacement for official Redis.*
