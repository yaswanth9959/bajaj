# hrx-sql-submitter

Spring Boot app that calls the HRX generateWebhook API on startup, composes final SQL, stores it to a file, and posts to the returned webhook with JWT.

## Build
mvn clean package

## Run
java -jar target/hrx-sql-submitter-1.0.0.jar
