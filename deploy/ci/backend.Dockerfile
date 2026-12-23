FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
# Apply signed security updates from this Alpine release even between Temurin rebuilds.
RUN apk --no-cache upgrade && java -version
WORKDIR /app
COPY app.jar /app/app.jar
USER 10001:10001
ENTRYPOINT ["java","-Xms32m","-Xmx155m","-XX:+UseSerialGC","-XX:ActiveProcessorCount=1","-XX:MaxDirectMemorySize=24m","-XX:ReservedCodeCacheSize=48m","-XX:-UsePerfData","-Djava.awt.headless=true","-jar","/app/app.jar"]
CMD ["--server.address=127.0.0.1","--server.port=8000","--spring.sql.init.mode=never","--spring.batch.jdbc.initialize-schema=never","--spring.batch.job.enabled=false","--newstoon.batch.recover-on-startup=false","--spring.datasource.hikari.maximum-pool-size=3","--server.tomcat.threads.max=12","--server.tomcat.threads.min-spare=1"]
