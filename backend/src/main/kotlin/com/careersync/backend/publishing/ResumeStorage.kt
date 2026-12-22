package com.careersync.backend.publishing

import java.io.InputStream
import java.net.URI
import java.time.Duration
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client

internal interface ResumeStorage {
    fun upload(key: String, pdf: ByteArray)
    fun open(key: String): InputStream
    fun delete(key: String)
}

@Component
internal class S3ResumeStorage(private val env: Environment) : ResumeStorage {
    private fun setting(name: String) = env.getRequiredProperty("CAREERSYNC_STORAGE_$name")
    private val clientDelegate = lazy {
        val endpoint = URI(setting("ENDPOINT"))
        require(endpoint.scheme == "https" && endpoint.host != null && endpoint.userInfo == null &&
            endpoint.query == null && endpoint.fragment == null)
        S3Client.builder().endpointOverride(endpoint).region(Region.of(setting("REGION")))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(setting("ACCESS_KEY"), setting("SECRET_KEY"))))
            .forcePathStyle(true)
            .requestChecksumCalculation(software.amazon.awssdk.core.checksums.RequestChecksumCalculation.WHEN_REQUIRED)
            .responseChecksumValidation(software.amazon.awssdk.core.checksums.ResponseChecksumValidation.WHEN_REQUIRED)
            .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(5))
                .socketTimeout(Duration.ofSeconds(30)))
            .overrideConfiguration { it.apiCallTimeout(Duration.ofSeconds(45)) }
            .build()
    }
    private val client by clientDelegate

    override fun upload(key: String, pdf: ByteArray) {
        client.putObject({ it.bucket(setting("BUCKET")).key(key).contentType("application/pdf") }, RequestBody.fromBytes(pdf))
    }

    override fun open(key: String): InputStream = client.getObject { it.bucket(setting("BUCKET")).key(key) }

    override fun delete(key: String) {
        client.deleteObject { it.bucket(setting("BUCKET")).key(key) }
    }

    @jakarta.annotation.PreDestroy
    fun close() {
        if (clientDelegate.isInitialized()) client.close()
    }
}
