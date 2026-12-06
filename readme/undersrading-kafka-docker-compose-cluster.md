# Understanding a Kafka Docker Compose Cluster

Kafka listeners can be confusing because a broker has two related but distinct
settings:

- `KAFKA_LISTENERS` defines the network addresses and ports where the broker
  binds and accepts connections.
- `KAFKA_ADVERTISED_LISTENERS` defines the addresses Kafka returns to clients
  for subsequent connections. These addresses must be reachable from the
  clients that use them.

For a deeper explanation, see
[Kafka Listeners – Explained](https://rmoff.net/2018/08/02/kafka-listeners-explained/).

## Example broker configuration

```yaml
kafka1:
  image: confluentinc/cp-kafka:7.3.2
  hostname: kafka1
  container_name: kafka1
  ports:
    - "9092:9092"
    - "29092:29092"
  environment:
    KAFKA_LISTENERS: INTERNAL://:19092,EXTERNAL://:9092,DOCKER://:29092
    KAFKA_ADVERTISED_LISTENERS: INTERNAL://kafka1:19092,EXTERNAL://${DOCKER_HOST_IP:-127.0.0.1}:9092,DOCKER://host.docker.internal:29092
    KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: INTERNAL:PLAINTEXT,EXTERNAL:PLAINTEXT,DOCKER:PLAINTEXT
    KAFKA_INTER_BROKER_LISTENER_NAME: INTERNAL
    KAFKA_ZOOKEEPER_CONNECT: "zoo1:2181"
    KAFKA_BROKER_ID: 1
    KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
    KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
    KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
```

The listener names (`INTERNAL`, `EXTERNAL`, and `DOCKER`) are labels. Each name
in `KAFKA_ADVERTISED_LISTENERS` must have a matching listener in
`KAFKA_LISTENERS` and an entry in `KAFKA_LISTENER_SECURITY_PROTOCOL_MAP`.

## How clients connect

| Listener | Advertised address | Intended client |
| --- | --- | --- |
| `INTERNAL` | `kafka1:19092` | Other brokers and applications on the same Docker network |
| `EXTERNAL` | `${DOCKER_HOST_IP:-127.0.0.1}:9092` | Applications running on the Docker host |
| `DOCKER` | `host.docker.internal:29092` | Docker clients connecting through the Docker host |

`ports` publishes container ports on the Docker host: for example,
`9092:9092` maps host port `9092` to container port `9092`. Port `19092` is not
published because it is intended for communication on the Docker network.
Containers on that same network should generally use `kafka1:19092` directly.
The `host.docker.internal` hostname is provided by Docker Desktop; on other
Docker setups, ensure that hostname resolves to the host if you use this
listener.

## What the listener settings do

- **`KAFKA_LISTENERS`** tells the broker which interfaces and ports to bind.
  The empty host in entries such as `INTERNAL://:19092` means it listens on all
  container interfaces.
- **`KAFKA_ADVERTISED_LISTENERS`** tells clients which host and port to use.
  Kafka returns these addresses as part of its metadata, so a client must be
  able to reach the address it receives—not just the bootstrap address it
  initially connected to.
- **`KAFKA_INTER_BROKER_LISTENER_NAME`** selects the listener brokers use to
  communicate with one another. `INTERNAL` is appropriate when brokers share a
  Docker network.
- **`KAFKA_LISTENER_SECURITY_PROTOCOL_MAP`** maps each listener name to its
  security protocol. `PLAINTEXT` means these connections are not encrypted.

The replication and minimum-ISR settings in this example are set to `1` for a
single-broker setup. A multi-broker cluster should use values appropriate to
its replication factor and availability requirements.
