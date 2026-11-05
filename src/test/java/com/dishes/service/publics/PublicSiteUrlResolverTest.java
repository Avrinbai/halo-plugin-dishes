package com.dishes.service.publics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;

class PublicSiteUrlResolverTest {

    @Test
    void normalizeOriginKeepsSchemeHostPort() {
        assertEquals("https://blog.example.com", PublicSiteUrlResolver.normalizeOrigin("https://blog.example.com/dishes"));
        assertEquals("https://blog.example.com:8443", PublicSiteUrlResolver.normalizeOrigin("https://blog.example.com:8443/"));
        assertEquals("https://blog.example.com", PublicSiteUrlResolver.normalizeOrigin("blog.example.com"));
        assertEquals("", PublicSiteUrlResolver.normalizeOrigin(""));
    }

    @Test
    void prefersConfiguredPublicBaseUrl() {
        var request = request(
            "http://127.0.0.1:8090/apis/plugins/dishes/public/meal-orders",
            "https://evil.example",
            null,
            null
        );
        var origin = PublicSiteUrlResolver.resolveOrigin("https://blog.example.com", request);
        assertEquals("https://blog.example.com", origin);
    }

    @Test
    void skipsPrivateRequestUriAndUsesOrigin() {
        var request = request(
            "http://127.0.0.1:8090/apis/plugins/dishes/public/meal-orders",
            "https://blog.example.com",
            null,
            null
        );
        var origin = PublicSiteUrlResolver.resolveOrigin("", request);
        assertEquals("https://blog.example.com", origin);
    }

    @Test
    void usesForwardedHeadersWhenOriginMissing() {
        var request = request(
            "http://10.0.0.8:8090/apis/plugins/dishes/public/meal-orders",
            null,
            "https",
            "menu.example.com"
        );
        var origin = PublicSiteUrlResolver.resolveOrigin("", request);
        assertEquals("https://menu.example.com", origin);
    }

    @Test
    void fallsBackToPrivateUriWhenNothingElseAvailable() {
        var request = request(
            "http://192.168.1.10:8090/apis/plugins/dishes/public/meal-orders",
            null,
            null,
            null
        );
        var origin = PublicSiteUrlResolver.resolveOrigin("", request);
        assertEquals("http://192.168.1.10:8090", origin);
    }

    @Test
    void detectsPrivateLiteralHosts() {
        assertTrue(PublicSiteUrlResolver.isPrivateOrLocalHost("http://127.0.0.1:8090"));
        assertTrue(PublicSiteUrlResolver.isPrivateOrLocalHost("http://192.168.0.1"));
        assertTrue(PublicSiteUrlResolver.isPrivateOrLocalHost("http://localhost:8090"));
        assertFalse(PublicSiteUrlResolver.isPrivateOrLocalHost("https://blog.example.com"));
    }

    @Test
    void joinOriginAndPath() {
        assertEquals("https://blog.example.com/dishes", PublicSiteUrlResolver.joinOriginAndPath("https://blog.example.com/", "/dishes"));
        assertEquals(
            "https://blog.example.com/plugins/dishes/assets/dishes-frontend/logo.png",
            PublicSiteUrlResolver.toAbsoluteUrl(
                "https://blog.example.com",
                "https",
                "/plugins/dishes/assets/dishes-frontend/logo.png"
            )
        );
    }

    private static ServerHttpRequest request(
        String requestUri,
        String origin,
        String forwardedProto,
        String forwardedHost
    ) {
        var request = mock(ServerHttpRequest.class);
        var headers = new HttpHeaders();
        if (origin != null) {
            headers.set(HttpHeaders.ORIGIN, origin);
        }
        if (forwardedProto != null) {
            headers.set("X-Forwarded-Proto", forwardedProto);
        }
        if (forwardedHost != null) {
            headers.set("X-Forwarded-Host", forwardedHost);
        }
        when(request.getHeaders()).thenReturn(headers);
        when(request.getURI()).thenReturn(URI.create(requestUri));
        return request;
    }
}
