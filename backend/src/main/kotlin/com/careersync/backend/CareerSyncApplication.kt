package com.careersync.backend

import java.util.TimeZone
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication(proxyBeanMethods = false)
class CareerSyncApplication

fun main(args: Array<String>) {
    // PostgreSQL JDBC sends the JVM's timezone when opening a connection.
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    runApplication<CareerSyncApplication>(*args)
}
