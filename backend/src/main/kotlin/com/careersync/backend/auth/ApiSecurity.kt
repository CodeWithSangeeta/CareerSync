package com.careersync.backend.auth

import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.http.HttpMethod
import org.springframework.security.authentication.AuthenticationServiceException
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.config.ObjectPostProcessor
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException
import org.springframework.security.oauth2.server.resource.introspection.OAuth2IntrospectionException
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class ApiSecurity {
    @Bean
    fun apiSecurityFilterChain(http: HttpSecurity, verifier: FirebaseIdentityVerifier): SecurityFilterChain {
        val health = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/health")
        val publicPdf = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/p/{token}")
        val publicDownload = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/p/{token}/download")
        val publicInline = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/p/{token}/pdf")
        val publicOriginal = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/p/{token}/original")
        val thumbnail = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/p/{token}/thumbnail")
        val bearer = DefaultBearerTokenResolver()
        val entryPoint = AuthenticationEntryPoint { _, response, error ->
            val unavailable = error is AuthenticationServiceException
            response.status = if (unavailable) 503 else 401
            response.contentType = "application/json"
            response.setHeader("Cache-Control", "no-store")
            if (!unavailable) response.setHeader("WWW-Authenticate", "Bearer")
            response.writer.write(
                if (unavailable) """{"error":"authentication_unavailable"}"""
                else """{"error":"unauthorized"}""",
            )
        }
        return http
            .headers { headers ->
                headers.frameOptions { it.disable() }
                headers.addHeaderWriter { request, response ->
                    response.setHeader("X-Frame-Options", if (publicInline.matches(request)) "SAMEORIGIN" else "DENY")
                }
            }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .requestCache { it.disable() }
            .csrf { it.disable() }
            .exceptionHandling { it.authenticationEntryPoint(entryPoint) }
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                    .requestMatchers(health, publicPdf, publicDownload, publicInline, publicOriginal, thumbnail).permitAll()
                    .anyRequest().authenticated()
            }
            .oauth2ResourceServer { resource ->
                resource.bearerTokenResolver { request ->
                    if (listOf(health, publicPdf, publicDownload, publicInline, publicOriginal, thumbnail).any { it.matches(request) }) null
                    else bearer.resolve(request)
                }
                resource.authenticationEntryPoint(entryPoint)
                resource.withObjectPostProcessor(object : ObjectPostProcessor<BearerTokenAuthenticationFilter> {
                    override fun <O : BearerTokenAuthenticationFilter> postProcess(filter: O): O {
                        filter.setAuthenticationFailureHandler(entryPoint::commence)
                        return filter
                    }
                })
                resource.opaqueToken { opaque ->
                    opaque.introspector { token ->
                        val uid = try {
                            verifier.verify(token)
                        } catch (_: InvalidFirebaseIdentity) {
                            throw BadOpaqueTokenException("Invalid credential")
                        } catch (_: FirebaseVerificationUnavailable) {
                            throw OAuth2IntrospectionException("Authentication unavailable")
                        }
                        DefaultOAuth2AuthenticatedPrincipal(uid, mapOf("sub" to uid), emptyList())
                    }
                }
            }
            .build()
    }
}
