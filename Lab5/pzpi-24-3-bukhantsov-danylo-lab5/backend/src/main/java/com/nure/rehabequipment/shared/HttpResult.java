package com.nure.rehabequipment.shared;

import org.springframework.http.ResponseEntity;

import java.net.URI;

public final class HttpResult {
    private HttpResult() {}

    public static <T> ResponseEntity<T> created(String path, T body) {
        return ResponseEntity.created(URI.create("/api/v1/" + path)).body(body);
    }

    public static <T> ResponseEntity<T> detail(T body, long version) {
        return ResponseEntity.ok().eTag("\"" + version + "\"").body(body);
    }
}
