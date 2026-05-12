.PHONY: dev dev-backend dev-frontend build build-docker up down test test-all test-backend test-frontend test-mcp clean

dev: dev-backend dev-frontend

dev-backend:
	mvn spring-boot:run -pl web-server

dev-frontend:
	cd frontend && npm run dev

build:
	mvn package -DskipTests -B
	cd frontend && npm ci && npm run build

build-docker:
	docker compose build

up:
	docker compose up -d

down:
	docker compose down

test: test-all

test-all: test-backend test-frontend test-mcp

test-backend:
	mvn test -B

test-frontend:
	cd frontend && npm test

test-mcp:
	cd mcp-server && npm test

clean:
	mvn clean
	cd frontend && rm -rf dist node_modules
