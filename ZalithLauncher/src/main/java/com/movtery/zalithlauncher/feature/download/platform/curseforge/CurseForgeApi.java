package com.movtery.zalithlauncher.feature.download.platform.curseforge;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;

/** Only official authenticated endpoints. API keys never enter URLs or error messages. */
public final class CurseForgeApi extends ApiHandler {
    public static final String BASE = "https://api.curseforge.com/v1";
    public static final String CONSOLE = "https://console.curseforge.com/";
    public static final String WEBSITE = "https://www.curseforge.com/minecraft";
    public enum Failure { MISSING, AUTH, RATE_LIMIT, NOT_FOUND, NETWORK, INVALID_RESPONSE }
    public static final class ApiException extends RuntimeException {
        public final Failure failure;
        ApiException(Failure failure) {
            super(message(failure));
            this.failure = failure;
        }
    }
    private static String message(Failure failure) {
        switch (failure) {
            case MISSING: return "CurseForge API key required (Launcher settings).";
            case AUTH: return "CurseForge rejected the API key or access is not permitted.";
            case RATE_LIMIT: return "CurseForge API rate limit reached. Try again later.";
            case NOT_FOUND: return "CurseForge file is unavailable through the official API.";
            case NETWORK: return "CurseForge service is unavailable. Try again later.";
            default: return "Unexpected CurseForge API response.";
        }
    }
    private final Supplier<String> key;
    public CurseForgeApi() { this(CurseForgeCredentials::get); }
    CurseForgeApi(Supplier<String> key) { super(BASE); this.key = key; }

    public static void validateKey(String candidate) {
        JsonObject result = new CurseForgeApi(() -> candidate).get("games/432", JsonObject.class);
        try {
            if (result.getAsJsonObject("data").get("id").getAsInt() != 432) throw new IllegalStateException();
        } catch (RuntimeException e) {
            throw new ApiException(Failure.INVALID_RESPONSE);
        }
    }
    static URL url(String endpoint, Map<String, Object> query) throws MalformedURLException {
        if (endpoint == null || !endpoint.matches("[a-zA-Z0-9_-]+(?:/[a-zA-Z0-9_-]+)*"))
            throw new IllegalArgumentException("Invalid CurseForge endpoint");
        StringBuilder b = new StringBuilder(BASE).append('/').append(endpoint);
        if (query != null && !query.isEmpty()) {
            b.append('?');
            for (Map.Entry<String, Object> entry : query.entrySet()) {
                if (b.charAt(b.length()-1) != '?') b.append('&');
                b.append(encode(entry.getKey()))
                 .append('=').append(encode(String.valueOf(entry.getValue())));
            }
        }
        return new URL(b.toString());
    }
    private static String encode(String value) {
        try { return URLEncoder.encode(value, "UTF-8"); }
        catch (UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }
    static Failure classify(int code) {
        if (code == 401 || code == 403) return Failure.AUTH;
        if (code == 429) return Failure.RATE_LIMIT;
        if (code == 404) return Failure.NOT_FOUND;
        return Failure.NETWORK;
    }
    private <T> T request(String endpoint, Map<String,Object> query, T body, Class<T> type) {
        String token = key.get();
        if (!CurseForgeCredentials.validFormat(token)) throw new ApiException(Failure.MISSING);
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) url(endpoint, query).openConnection();
            conn.setInstanceFollowRedirects(false); // never forward API key to another host
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("x-api-key", token);
            if (body != null) {
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type","application/json");
                conn.setDoOutput(true);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(new Gson().toJson(body).getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new ApiException(classify(code));
            try (Reader reader = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                T response = new Gson().fromJson(reader,type);
                if (response == null) throw new ApiException(Failure.INVALID_RESPONSE);
                return response;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            // Do not retain response bodies, request details, or nested exceptions.
            throw new ApiException(e instanceof IOException ? Failure.NETWORK : Failure.INVALID_RESPONSE);
        } finally { if (conn != null) conn.disconnect(); }
    }
    @Override public <T> T get(String endpoint, Class<T> type) { return request(endpoint,null,null,type); }
    @Override public <T> T get(String endpoint, HashMap<String,Object> query, Class<T> type) { return request(endpoint,query,null,type); }
    @Override public <T> T post(String endpoint,T body,Class<T> type) { return request(endpoint,null,body,type); }
    @Override public <T> T post(String endpoint,HashMap<String,Object> query,T body,Class<T> type) { return request(endpoint,query,body,type); }
}
