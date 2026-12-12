# Distributed HTTP Long Polling with Spring Boot and Redis

A hands-on Java project demonstrating **HTTP Long Polling across multiple Spring Boot instances**, with **Redis Pub/Sub** delivering payment-status notifications between instances.

## The problem

Imagine a client waiting for a bank payment result:

1. The client sends `GET /payments/TXN123/status` to **Server A**.
2. Server A keeps the HTTP response pending while the bank processes the payment.
3. The bank sends a webhook to **Server B**, not Server A.
4. Server B cannot directly access Server A's in-memory waiting HTTP requests.

**Solution:** Server B publishes a payment event to Redis. Both servers subscribe to the same channel; Server A receives the event and completes the waiting response.

## Architecture

```text
                            Client
                              |
                GET /payments/TXN123/status
                              |
                              v
                     Spring Boot A :8081
                       DeferredResult
                       (HTTP waiting)
                              ^
                              |
                       Redis subscriber
                              |
                              |
                      +---------------+
                      | Redis Pub/Sub |
                      | payment-status|
                      +---------------+
                              ^
                              |
                        Redis publish
                              |
                     Spring Boot B :8082
                              ^
                              |
                  POST /payments/TXN123/callback
                       ?status=SUCCESS
                              |
                         Bank webhook
```

Both application instances can accept status requests and callbacks. The diagram shows a cross-instance case to explain why Redis is useful.

## Technology stack

- Java 21
- Spring Boot 4.2.0
- Spring MVC `DeferredResult`
- Spring Data Redis / Redis Pub/Sub
- Docker (for local Redis)
- Gradle
- REST APIs and `curl`

## How the flow works

1. **Register:** A client calls `GET /payments/{id}/status` on Server A.
2. **Wait asynchronously:** Server A registers a `DeferredResult<String>` in a local map keyed by payment ID. The HTTP response remains open without occupying the original request-processing thread.
3. **Receive callback:** A bank (simulated by `curl`) calls `POST /payments/{id}/callback?status=SUCCESS` on Server B.
4. **Notify local clients:** Server B completes any requests waiting on that same instance.
5. **Publish event:** Server B publishes an event such as `TXN123:SUCCESS` to the Redis channel `payment-status`.
6. **Broadcast:** Redis delivers the message to subscribers on both application instances.
7. **Complete remote waiter:** Server A receives the message and calls `setResult("SUCCESS")` on the waiting `DeferredResult`.
8. **Respond:** The original HTTP client receives `SUCCESS`.

If no matching callback arrives within the configured timeout (30 seconds in this demo), the waiting request returns `TIMEOUT`.

> **Note:** The in-memory waiting-request maps are separate in each JVM. Redis distributes *notifications*, not the actual `DeferredResult` objects.

## Project structure

This repository contains two Spring Boot service folders. Each can run as an independent application instance. Refer to the folder names in the repository and run Gradle commands inside the relevant folder.

```text
repository-root/
├── README.md
├── <service-folder-1>/
│   ├── src/
│   ├── build.gradle
│   └── gradlew
└── <service-folder-2>/
    ├── src/
    ├── build.gradle
    └── gradlew
```

## Prerequisites

- JDK 21
- Docker Desktop with the Docker engine running
- A terminal with `curl`
- Two Spring Boot applications configured to connect to Redis on `localhost:6379`

## Run locally

### 1. Start Redis

If the container does not exist yet:

```bash
docker run -d --name longpool-redis -p 6379:6379 redis:7-alpine
```

If you created the container previously:

```bash
docker start longpool-redis
```

Verify Redis:

```bash
docker exec longpool-redis redis-cli ping
# PONG
```

Optional: make the existing container restart when Docker Desktop starts:

```bash
docker update --restart unless-stopped longpool-redis
```

### 2. Start Server A (port 8081)

From the directory of the first Spring Boot service:

```bash
./gradlew bootRun --args='--server.port=8081 --app.redis.enabled=true'
```

### 3. Start Server B (port 8082)

From the directory of the second Spring Boot service:

```bash
./gradlew bootRun --args='--server.port=8082 --app.redis.enabled=true'
```

If both ports are instead served by separate instances of the **same** Gradle project, build the JAR once and start the second instance with:

```bash
./gradlew bootJar
java -jar "$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' -print -quit)" \
  --server.port=8082 --app.redis.enabled=true
```

**Configuration example:**

```properties
server.port=${SERVER_PORT:8081}
spring.data.redis.host=localhost
spring.data.redis.port=6379
app.redis.enabled=${REDIS_ENABLED:false}
app.long-polling.timeout=30000
```

Enable Redis on **both** instances when testing cross-instance communication.

## Test the APIs

### Check configuration (if the debug endpoint is present)

```bash
curl http://localhost:8081/payments/TXN123/debug
curl http://localhost:8082/payments/TXN123/debug
```

Both should report `redisEnabled: true`.

### Terminal 1: start a waiting request on Server A

```bash
curl -i http://localhost:8081/payments/TXN123/status
```

The connection stays open until the callback arrives or the request times out.

### Terminal 2: simulate a bank callback on Server B

Run this **within 30 seconds** of starting the previous request:

```bash
curl -X POST 'http://localhost:8082/payments/TXN123/callback?status=SUCCESS'
```

Example callback response:

```json
{
  "paymentId": "TXN123",
  "status": "SUCCESS",
  "handledBy": "8082"
}
```

**Expected result in Terminal 1:**

```text
HTTP/1.1 200 OK

SUCCESS
```

This demonstrates that a callback handled by **Server B** can complete a request waiting on **Server A**.

### Test timeout

```bash
curl -i http://localhost:8081/payments/TXN999/status
```

Do not send a callback. After approximately 30 seconds, the response should contain `TIMEOUT`.

### Inspect Redis Pub/Sub messages

In another terminal:

```bash
docker exec -it longpool-redis redis-cli SUBSCRIBE payment-status
```

Repeat the callback test using a fresh payment ID. You should see a message such as `TXN456:SUCCESS`.

## Key concepts

| Concept | Purpose |
| --- | --- |
| HTTP Long Polling | Hold a request until new data is available or a timeout occurs. |
| `DeferredResult` | Complete an asynchronous Spring MVC response later. |
| Local waiting-request map | Track pending responses on a particular JVM. |
| Redis Pub/Sub | Broadcast status events to every subscribed application instance. |
| Bank webhook | Notify the backend when a payment result becomes available. |
| Timeout and cleanup | Prevent waiting requests from remaining registered indefinitely. |

## Production considerations

This is a **learning/demo project**, not a complete production payment system. Before using this design for real payments, consider:

- **Persist payment state:** Use a database as the source of truth; in-memory waiters are temporary.
- **Callback-before-polling race:** Read the persisted status before registering a waiter and recheck/coordinate registration to avoid missing an event.
- **Message loss:** Redis Pub/Sub is not durable. A disconnected subscriber can miss a notification; use status rechecks and, where appropriate, a durable messaging mechanism.
- **Idempotency:** Process repeated bank callbacks safely.
- **Security:** Authenticate bank callbacks and verify payment IDs, amounts, and transaction ownership.
- **Concurrency:** Use database transactions and appropriate locking/atomic updates for financial balances; JVM `synchronized` does not protect multiple instances.
- **Reliability:** Publish events only after the payment state is committed; consider a transactional outbox.
- **Scale:** Set appropriate HTTP, proxy, and load-balancer timeouts, and monitor the number of open long-poll connections.

## Future improvements

- Store payment statuses in a database.
- Add integration tests with Testcontainers Redis.
- Add a load balancer and test callbacks across multiple instances.
- Add metrics, structured logs, and tracing.
- Compare Long Polling with Server-Sent Events (SSE) and WebSockets.

## Author

Shubham Kumar

**Repository:** https://github.com/Shubham10092002/long_pooling
