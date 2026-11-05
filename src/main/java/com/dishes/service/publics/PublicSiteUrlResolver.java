package com.dishes.service.publics;

import java.net.InetAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;

/**
 * 解析对外可访问的站点 Origin（scheme://host[:port]），供通知卡片等场景使用。
 * 优先级：显式配置 → Origin → X-Forwarded-* → Referer → 请求 URI；并尽量跳过私网地址。
 */
public final class PublicSiteUrlResolver {

    private PublicSiteUrlResolver() {}

    public static String resolveOrigin(String configuredBaseUrl, ServerHttpRequest request) {
        List<String> candidates = new ArrayList<>(6);
        addIfPresent(candidates, normalizeOrigin(configuredBaseUrl));
        if (request != null) {
            HttpHeaders headers = request.getHeaders();
            addIfPresent(candidates, normalizeOrigin(headers.getFirst(HttpHeaders.ORIGIN)));
            addIfPresent(candidates, originFromForwarded(headers));
            addIfPresent(candidates, normalizeOrigin(headers.getFirst(HttpHeaders.REFERER)));
            addIfPresent(candidates, originFromRequestUri(request));
        }

        String fallback = "";
        for (String candidate : candidates) {
            if (candidate.isBlank()) continue;
            if (fallback.isBlank()) fallback = candidate;
            if (!isPrivateOrLocalHost(candidate)) {
                return candidate;
            }
        }
        return fallback;
    }

    public static String joinOriginAndPath(String origin, String path) {
        var base = origin == null ? "" : origin.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        var p = path == null ? "" : path.trim();
        if (p.isBlank()) return base;
        if (!p.startsWith("/")) p = "/" + p;
        return base + p;
    }

    public static String toAbsoluteUrl(String origin, String scheme, String rawUrl) {
        var value = rawUrl == null ? "" : rawUrl.trim();
        if (value.isBlank()) return "";
        if (value.startsWith("http://") || value.startsWith("https://")) return value;
        if (value.startsWith("//")) {
            var s = (scheme == null || scheme.isBlank()) ? "https" : scheme;
            return s + ":" + value;
        }
        var base = origin == null ? "" : origin.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (value.startsWith("/")) return base + value;
        return base + "/" + value;
    }

    /** 规范化为 origin；非法则返回空串。 */
    public static String normalizeOrigin(String raw) {
        if (raw == null) return "";
        var v = raw.trim();
        if (v.isBlank()) return "";
        try {
            URI uri;
            if (v.startsWith("http://") || v.startsWith("https://")) {
                uri = URI.create(v);
            } else if (v.startsWith("//")) {
                uri = URI.create("https:" + v);
            } else {
                // 允许只填域名
                uri = URI.create("https://" + v.replaceFirst("^/+", ""));
            }
            var scheme = uri.getScheme();
            var authority = uri.getAuthority();
            if (scheme == null || authority == null || authority.isBlank()) return "";
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) return "";
            return scheme + "://" + authority;
        } catch (Exception ignored) {
            return "";
        }
    }

    public static boolean isPrivateOrLocalHost(String origin) {
        try {
            var uri = URI.create(origin);
            var host = uri.getHost();
            if (host == null || host.isBlank()) return true;
            var h = host.toLowerCase(Locale.ROOT);
            if ("localhost".equals(h) || "host.docker.internal".equals(h) || h.endsWith(".local")) {
                return true;
            }
            // 仅对字面量 IP 分类，避免对公网域名做 DNS
            if (!isLiteralIp(h)) {
                return false;
            }
            InetAddress addr = InetAddress.getByName(h);
            return addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress();
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isLiteralIp(String host) {
        if (host.indexOf(':') >= 0) {
            return true;
        }
        var parts = host.split("\\.");
        if (parts.length != 4) return false;
        for (var part : parts) {
            try {
                int n = Integer.parseInt(part);
                if (n < 0 || n > 255) return false;
            } catch (NumberFormatException ex) {
                return false;
            }
        }
        return true;
    }

    private static void addIfPresent(List<String> list, String value) {
        if (value != null && !value.isBlank()) {
            list.add(value);
        }
    }

    private static String originFromForwarded(HttpHeaders headers) {
        var forwardedHost = firstCsv(headers.getFirst("X-Forwarded-Host"));
        if (forwardedHost.isBlank()) {
            forwardedHost = firstCsv(headers.getFirst(HttpHeaders.HOST));
        }
        if (forwardedHost.isBlank()) return "";

        var proto = firstCsv(headers.getFirst("X-Forwarded-Proto"));
        if (proto.isBlank()) proto = "https";
        proto = proto.toLowerCase(Locale.ROOT);
        if (!"http".equals(proto) && !"https".equals(proto)) proto = "https";
        return normalizeOrigin(proto + "://" + forwardedHost);
    }

    private static String originFromRequestUri(ServerHttpRequest request) {
        try {
            var uri = request.getURI();
            var scheme = uri.getScheme();
            var authority = uri.getAuthority();
            if (scheme == null || authority == null) return "";
            return normalizeOrigin(scheme + "://" + authority);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String firstCsv(String raw) {
        if (raw == null) return "";
        var v = raw.trim();
        if (v.isBlank()) return "";
        int comma = v.indexOf(',');
        return (comma < 0 ? v : v.substring(0, comma)).trim();
    }
}
