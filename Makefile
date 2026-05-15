SHELL := /bin/zsh

JAVA_BIN ?= java
MAVEN ?= mvn
DOCKER_COMPOSE ?= docker compose
APP_JAR := target/mq-demo-0.0.1-SNAPSHOT.jar

.PHONY: help check-java up down reset ps logs build app package test migrate migrate-info mq-bootstrap seed

help:
	@echo "Targets:"
	@echo "  make up         Start PostgreSQL and IBM MQ with Docker Compose"
	@echo "  make down       Stop Docker Compose services"
	@echo "  make reset      Stop services and remove volumes"
	@echo "  make ps         Show Docker Compose status"
	@echo "  make logs       Tail Docker Compose logs"
	@echo "  make build      Compile the application"
	@echo "  make package    Build the runnable jar"
	@echo "  make app        Run the Spring Boot app with Maven"
	@echo "  make test       Run the full Maven test suite"
	@echo "  make migrate    Apply Flyway migrations to the local Postgres"
	@echo "  make migrate-info Show Flyway migration status"
	@echo "  make mq-bootstrap Create MQ topic objects and grant app permissions"
	@echo "  make seed       Trigger the CSV seed endpoint"

check-java:
	@JAVA_VERSION=`$(JAVA_BIN) -version 2>&1 | head -n 1`; \
	if ! echo "$$JAVA_VERSION" | rg -q '"21(\.|"| )'; then \
		echo "Java 21 is required. Current version: $$JAVA_VERSION"; \
		echo "Set JAVA_HOME to a Java 21 installation before running this target."; \
		exit 1; \
	fi

up:
	$(DOCKER_COMPOSE) up -d
	$(MAKE) mq-bootstrap

down:
	$(DOCKER_COMPOSE) down

reset:
	$(DOCKER_COMPOSE) down -v

ps:
	$(DOCKER_COMPOSE) ps

logs:
	$(DOCKER_COMPOSE) logs -f

build: check-java
	$(MAVEN) compile

package: check-java
	$(MAVEN) clean package

app: check-java
	$(MAVEN) spring-boot:run

test: check-java
	$(MAVEN) test

migrate: check-java
	$(MAVEN) flyway:migrate

migrate-info: check-java
	$(MAVEN) flyway:info

mq-bootstrap:
	bash scripts/bootstrap-mq.sh

seed:
	curl -X POST "http://localhost:8080/api/demo/seed?path=src/main/resources/sample-data/businessAccount.csv"
