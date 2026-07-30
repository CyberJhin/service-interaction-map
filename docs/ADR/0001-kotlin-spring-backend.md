# ADR 0001: Kotlin and Spring Boot backend

Status: Accepted

The backend uses Kotlin 2.x, Java 21, Spring Boot 3.x, and Gradle Kotlin DSL as
required by the specification. Domain models and extraction logic remain free
of Spring dependencies; Spring is restricted to application wiring and future
input/API adapters.
