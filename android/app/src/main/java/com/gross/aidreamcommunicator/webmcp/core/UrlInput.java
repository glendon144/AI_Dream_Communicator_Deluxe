package com.gross.aidreamcommunicator.webmcp.core;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.Locale;

/** Address-bar input handling and URL scheme safety checks. */
public final class UrlInput {
    public static final String SEARCH_PREFIX = "https://duckduckgo.com/?q=";

    private UrlInput() {}

    /** Turns whatever the user typed into a loadable URL (or a search URL). */
    public static String toUrl(String input) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) return "";
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) return text;
        if (lower.equals("about:blank")) return "about:blank";
        boolean hasSpace = text.indexOf(' ') >= 0;
        if (!hasSpace && hasScheme(lower)) {
            // Some other scheme: returned unchanged so the caller can refuse it.
            return text;
        }
        if (!hasSpace && looksLikeHost(lower)) {
            boolean local = lower.startsWith("localhost") || lower.matches("^(\\d{1,3}\\.){3}\\d{1,3}([:/].*)?$");
            return (local ? "http://" : "https://") + text;
        }
        return SEARCH_PREFIX + encode(text);
    }

    private static boolean hasScheme(String lower) {
        // "host:8080" is a port, not a scheme.
        return lower.matches("^[a-z][a-z0-9+.-]*:.*") && !lower.matches("^[^/:]+:\\d{1,5}(/.*)?$");
    }

    private static boolean looksLikeHost(String lower) {
        String host = lower;
        int cut = indexOfAny(host, "/?#");
        if (cut >= 0) host = host.substring(0, cut);
        int colon = host.lastIndexOf(':');
        if (colon >= 0) host = host.substring(0, colon);
        if (host.isEmpty()) return false;
        if (host.equals("localhost")) return true;
        return host.matches("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$");
    }

    private static int indexOfAny(String s, String chars) {
        int best = -1;
        for (int i = 0; i < chars.length(); i++) {
            int at = s.indexOf(chars.charAt(i));
            if (at >= 0 && (best < 0 || at < best)) best = at;
        }
        return best;
    }

    /** Only web content may be loaded into a tab. */
    public static boolean isLoadable(String url) {
        if (url == null) return false;
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.equals("about:blank");
    }

    /** Schemes that may be handed to another app after the user agrees. */
    public static boolean isExternalHandOff(String url) {
        if (url == null) return false;
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("mailto:") || lower.startsWith("tel:") || lower.startsWith("sms:")
                || lower.startsWith("geo:");
    }

    /** scheme://host[:port] of a URL, or "" when it has no http(s) origin. */
    public static String originOf(String url) {
        if (!isLoadable(url) || url.startsWith("about:")) return "";
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) return "";
            StringBuilder sb = new StringBuilder();
            sb.append(scheme.toLowerCase(Locale.ROOT)).append("://").append(host.toLowerCase(Locale.ROOT));
            if (uri.getPort() >= 0) sb.append(':').append(uri.getPort());
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Whether {@code current} is already "on" {@code homepage} for the purpose
     * of running a manifest action there. Compares origins, and path prefixes
     * when the homepage names a path.
     */
    public static boolean isOnHomepage(String current, String homepage) {
        if (homepage == null || homepage.trim().isEmpty()) return true;
        String originA = originOf(current);
        String originB = originOf(homepage);
        if (originA.isEmpty() || !originA.equals(originB)) return false;
        try {
            String pathB = new URI(homepage.trim()).getPath();
            if (pathB == null || pathB.isEmpty() || pathB.equals("/")) return true;
            String pathA = new URI(current.trim()).getPath();
            return pathA != null && pathA.startsWith(pathB);
        } catch (Exception e) {
            return false;
        }
    }

    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
