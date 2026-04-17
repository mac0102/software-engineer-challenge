FROM maven:3.9.9-eclipse-temurin-17

WORKDIR /app

COPY . /app

CMD ["mvn", "spring-boot:run"]
