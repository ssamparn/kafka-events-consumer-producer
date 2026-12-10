## Set up Kafka broker in KRaft Mode

- Navigate to the path where the **kafka-single-node-setup.yml** is located and then run the below command.

```bash
$ cd workspace/
$ docker-compose -f single-node-kafka-cluster.yml up
```

### Produce and Consume the Messages

#### Log in to the container by running the below command.

```bash
$ docker ps
$ docker exec -it <container-name> bash
$ docker exec -it kafka bash
```

#### Consume Messages from item-event topic.

```bash
$ kafka-console-consumer --bootstrap-server kafka-1:19092 \
--topic item-event-topic \
--from-beginning
```

#### Consume Messages from dead letter topic.

```bash
$ kafka-console-consumer --bootstrap-server kafka-1:19092 \
--topic item-event-topic.dlt \
--from-beginning
```

#### Consume Messages from retry topic.

```bash
$ kafka-console-consumer --bootstrap-server kafka-1:19092 \
--topic item-event-topic.retry \
--from-beginning
```

#### Consume Messages With Headers
```bash
$ kafka-console-consumer --bootstrap-server kafka:19092 \
                       --topic library-events.DLT \
                       --property "print.headers=true" \
                       --property "print.timestamp=true" 
```

### Setting up min.insync.replica

- Topic - library-events

```bash
$ kafka-configs --bootstrap-server localhost:9092 --entity-type topics --entity-name library-events \
--alter --add-config min.insync.replicas=2
```