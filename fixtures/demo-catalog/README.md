# Demo catalog

Upload the contents of this directory as a ZIP archive.

Expected graph:

- `application-service` → `document-service` via REST and Kafka;
- `application-service` → `payment-service` via REST;
- `application-service` → `customer-service` via REST;
- `application-service` → `email-service` via RabbitMQ.

Use `application-service` as the root and switch between radial and layered
layouts to inspect the graph.
