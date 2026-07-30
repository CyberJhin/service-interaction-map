# Progressive expansion demo

Ожидаемый сценарий при глубине 1:

1. Ключевой `application-service` показывает только прямых соседей.
2. Раскрытие `order-service` добавляет `billing-service` и `inventory-service`.
3. Раскрытие `billing-service` добавляет `bank-gateway`.
4. Раскрытие `inventory-service` добавляет `warehouse-service`.

В архиве также есть REST, Kafka, RabbitMQ и двунаправленная связь между
`application-service` и `customer-profile-service`.
